package cassebrique;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Enumeration;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Partie a deux ordinateurs (TCP). L'HOTE (joueur blanc) fait tourner toute la simulation et envoie ~60 images
 * par seconde ; l'INVITE (joueur noir) n'envoie que la position de sa raquette et ses clics, et affiche ce qu'il recoit.
 * Les fils reseau ne touchent jamais au jeu : tout passe par des files, lues dans pump() depuis le fil du jeu.
 * Aucune dependance a JavaFX.
 */
final class NetSession {
    enum Status { IDLE, LISTENING, CONNECTING, CONNECTED }

    static final int PORT = 5757;
    private static final int VERSION = 2;
    private static final int READ_TIMEOUT_MS = 8000;

    private static final int T_HELLO = 0, T_START = 1, T_SNAP = 2, T_INPUT = 3, T_ACTION = 4, T_PAUSE = 5,
            T_RESULTS = 6, T_LOBBY = 7, T_QUIT = 8, T_PING = 9,
            T_WINS = 10, T_MATCH_END = 11;

    volatile Status status = Status.IDLE;
    volatile String message = "";
    String lastAddress = "";
    volatile String localAddresses = "";

    private final Game game;
    private volatile boolean host;
    private volatile boolean closing;
    private volatile ServerSocket server;
    private volatile Socket socket;
    private volatile String lostReason;
    private final ConcurrentLinkedQueue<byte[]> inbox = new ConcurrentLinkedQueue<byte[]>();
    private volatile LinkedBlockingQueue<byte[]> outbox = new LinkedBlockingQueue<byte[]>();
    private int generation; // distingue les connexions successives (un vieux fil ne doit rien changer)

    private double snapAcc, pingAcc;

    // Regulation du rythme : l'hote n'avance pas plus vite que ce que l'invite affiche.
    private static final double LATE_SLOW = 0.050, LATE_STOP = 0.120; // retard anormal (s) : debut du ralenti / arret
    private final long[] sentAt = new long[1024];  // hote : date d'envoi des dernieres images
    private int seq, ackSeq, startSeq;             // hote : derniere image envoyee / confirmee / 1re de la partie
    private double lagMin, lagMinOld;              // hote : delai aller-retour normal (minimum sur 3 a 6 s)
    private long lagBucket;
    private double pace = 1;                       // hote : vitesse du jeu, de 0 (arret) a 1 (normal)
    private int lastSeen;                          // invite : numero de la derniere image recue
    double hostPace = 1;                           // invite : vitesse annoncee par l'hote

    double pace() {
        return pace;
    }

    private void onAck(int a) {
        if (a <= ackSeq || a > seq || seq - a >= sentAt.length) return;
        ackSeq = a;
        if (a < startSeq) return;
        long now = System.nanoTime();
        double lag = (now - sentAt[a % sentAt.length]) / 1e9;
        if (now - lagBucket > 3000000000L) {
            lagMinOld = lagMin;
            lagMin = lag;
            lagBucket = now;
        } else {
            lagMin = Math.min(lagMin, lag);
        }
    }

    private void updatePace() {
        if (ackSeq < startSeq) { // l'invite n'a pas encore affiche la partie : on l'attend
            pace = 0;
            return;
        }
        double late = (System.nanoTime() - sentAt[ackSeq % sentAt.length]) / 1e9 - Math.min(lagMin, lagMinOld);
        pace = Math.max(0, Math.min(1, (LATE_STOP - late) / (LATE_STOP - LATE_SLOW)));
    }
    private final ByteArrayOutputStream evBuf = new ByteArrayOutputStream();
    private final DataOutputStream ev = new DataOutputStream(evBuf);
    private int evCount;
    private byte[] lastBricks = new byte[0];
    private int snapCount;
    volatile int lastSnapBytes;       // diagnostic : taille de la derniere image envoyee

    NetSession(Game game) {
        this.game = game;
    }

    boolean connected() {
        return status == Status.CONNECTED;
    }

    boolean isHost() {
        return host;
    }

    // ------------------------------------------------------------------ connexion

    /** Hote : attend un joueur sur le port PORT. */
    void host() {
        close();
        closing = false;
        host = true;
        status = Status.LISTENING;
        message = "";
        localAddresses = findAddresses();
        final int gen = ++generation;
        Thread t = new Thread(new Runnable() {
            public void run() {
                ServerSocket ss = null;
                try {
                    ss = new ServerSocket();
                    ss.setReuseAddress(true);
                    ss.bind(new InetSocketAddress(PORT));
                    server = ss;
                    Socket s = ss.accept();
                    ss.close();
                    if (gen != generation) {
                        s.close();
                        return;
                    }
                    attach(s, gen);
                } catch (IOException e) {
                    if (gen == generation && !closing) {
                        status = Status.IDLE;
                        message = "Impossible d'\u00e9couter sur le port " + PORT + " (d\u00e9j\u00e0 utilis\u00e9 ?)";
                    }
                } finally {
                    if (ss != null) {
                        try {
                            ss.close();
                        } catch (IOException e) {
                            // ignore
                        }
                    }
                }
            }
        }, "net-accept");
        t.setDaemon(true);
        t.start();
    }

    /** Invite : se connecte a "adresse" ou "adresse:port". */
    void join(final String address) {
        close();
        closing = false;
        host = false;
        lastAddress = address;
        status = Status.CONNECTING;
        message = "Connexion \u00e0 " + address + "...";
        final int gen = ++generation;
        Thread t = new Thread(new Runnable() {
            public void run() {
                String h = address;
                int port = PORT;
                int c = address.lastIndexOf(':');
                if (c > 0 && address.indexOf(':') == c) { // un seul ':' = adresse:port (pas d'IPv6 ici)
                    try {
                        port = Integer.parseInt(address.substring(c + 1).trim());
                        h = address.substring(0, c).trim();
                    } catch (NumberFormatException e) {
                        // on garde tout comme nom d'hote
                    }
                }
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress(h, port), 6000);
                    if (gen != generation) {
                        s.close();
                        return;
                    }
                    attach(s, gen);
                } catch (IOException e) {
                    try {
                        s.close();
                    } catch (IOException e2) {
                        // ignore
                    }
                    if (gen == generation && !closing) {
                        status = Status.IDLE;
                        message = "Connexion impossible (" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + ")";
                    }
                }
            }
        }, "net-connect");
        t.setDaemon(true);
        t.start();
    }

    private void attach(Socket s, final int gen) throws IOException {
        s.setTcpNoDelay(true);
        s.setSendBufferSize(16384); // petit tampon : si le reseau est lent, on saute des images au lieu d'accumuler du retard
        s.setSoTimeout(READ_TIMEOUT_MS);
        socket = s;
        final DataInputStream in = new DataInputStream(s.getInputStream());
        final DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(s.getOutputStream(), 8192));
        final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<byte[]>();
        outbox = q;
        message = "Connect\u00e9, v\u00e9rification...";
        sendHello();

        Thread w = new Thread(new Runnable() {
            public void run() {
                try {
                    while (true) {
                        byte[] m = q.take();
                        if (m.length == 0) return; // signal d'arret
                        out.writeInt(m.length);
                        out.write(m);
                        if (q.isEmpty()) out.flush();
                    }
                } catch (Exception e) {
                    fail(gen, "Connexion perdue");
                }
            }
        }, "net-write");
        w.setDaemon(true);
        w.start();

        Thread r = new Thread(new Runnable() {
            public void run() {
                try {
                    while (true) {
                        int len = in.readInt();
                        if (len <= 0 || len > 2000000) throw new IOException("message invalide");
                        byte[] b = new byte[len];
                        in.readFully(b);
                        if (gen != generation) return;
                        inbox.add(b);
                    }
                } catch (SocketTimeoutException e) {
                    fail(gen, "Plus de r\u00e9ponse de l'autre ordinateur");
                } catch (Exception e) {
                    fail(gen, "Connexion perdue");
                }
            }
        }, "net-read");
        r.setDaemon(true);
        r.start();
    }

    private void fail(int gen, String why) {
        if (gen != generation || closing) return;
        lostReason = why;
    }

    /** Ferme tout (sans prevenir le jeu : c'est lui qui le demande). */
    void close() {
        closing = true;
        generation++;
        seq = ackSeq = startSeq = lastSeen = 0;
        pace = hostPace = 1;
        lostReason = null;
        try {
            if (outbox != null) outbox.offer(new byte[0]);
        } catch (Exception e) {
            // ignore
        }
        closeQuiet(server);
        closeQuiet(socket);
        server = null;
        socket = null;
        inbox.clear();
        evBuf.reset();
        evCount = 0;
        status = Status.IDLE;
        message = "";
    }

    private static void closeQuiet(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException e) {
                // ignore
            }
        }
    }

    private static String findAddresses() {
        StringBuilder sb = new StringBuilder();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof Inet4Address && !a.isLinkLocalAddress()) {
                        if (sb.length() > 0) sb.append("   ");
                        sb.append(a.getHostAddress());
                    }
                }
            }
        } catch (IOException e) {
            // ignore
        }
        return sb.length() == 0 ? "(adresse introuvable)" : sb.toString();
    }

    // ------------------------------------------------------------------ envoi

    private void send(byte[] m) {
        if (status == Status.IDLE) return;
        outbox.offer(m);
    }

    private static DataOutputStream begin(ByteArrayOutputStream bo, int type) throws IOException {
        DataOutputStream d = new DataOutputStream(bo);
        d.writeByte(type);
        return d;
    }

    private void simple(int type) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            begin(bo, type);
            send(bo.toByteArray());
        } catch (IOException e) {
            // ne peut pas arriver (flux en memoire)
        }
    }

    private void sendHello() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            begin(bo, T_HELLO).writeInt(VERSION);
            outbox.offer(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
    }

    void sendStart(int level, int theme, int matchNo, int matchTotal) {
        startSeq = seq + 1;
        lagMin = lagMinOld = 1e9;
        lagBucket = System.nanoTime();
        pace = 0;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream d = begin(bo, T_START);
            d.writeInt(level);
            d.writeByte(theme);
            d.writeByte(matchNo);
            d.writeByte(matchTotal);
            send(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
        snapAcc = 1;
    }

    void sendAction() {
        simple(T_ACTION);
    }

    void sendPause() {
        simple(T_PAUSE);
    }

    void sendQuit() {
        simple(T_QUIT);
    }

    void sendLobby() {
        simple(T_LOBBY);
    }

    void sendResults() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream d = begin(bo, T_RESULTS);
            d.writeUTF(game.resultTitle);
            d.writeUTF(game.resultNote);
            d.writeByte(game.winner + 1);
            d.writeByte(game.eliminatedMask);
            for (Paddle p : game.paddles) {
                d.writeInt(p.score);
                for (int i = 0; i < Paddle.CATS; i++) d.writeInt(p.pts[i]);
            }
            for (int w : game.wins) d.writeInt(w);
            send(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
    }

    void sendWins() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream d = begin(bo, T_WINS);
            for (int w : game.wins) d.writeInt(w);
            send(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
    }

    void sendMatchEnd() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream d = begin(bo, T_MATCH_END);
            d.writeByte(game.matchResults.size());
            for (int[] r : game.matchResults) {
                for (int v : r) d.writeInt(v);
            }
            send(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
    }

    // ------------------------------------------------------------------ evenements (hote -> invite)

    /** Enregistre les sons et effets de l'hote pour les envoyer avec la prochaine image. */
    Game.Events eventSink() {
        evBuf.reset();
        evCount = 0;
        return new Game.Events() {
            public void sound(Sfx s) {
                if (!ready(8)) return;
                try {
                    ev.writeByte(1);
                    ev.writeByte(s.ordinal());
                    evCount++;
                } catch (IOException e) {
                    // ignore
                }
            }

            public void spawn(double x, double y, int n, double hue, double speed) {
                if (!ready(16)) return;
                try {
                    ev.writeByte(2);
                    ev.writeFloat((float) x);
                    ev.writeFloat((float) y);
                    ev.writeByte(n);
                    ev.writeShort((int) hue);
                    ev.writeShort((int) speed);
                    evCount++;
                } catch (IOException e) {
                    // ignore
                }
            }

            public void beam(boolean vertical, double pos, double a, double b, double thick) {
                if (!ready(32)) return;
                try {
                    ev.writeByte(3);
                    ev.writeBoolean(vertical);
                    ev.writeFloat((float) pos);
                    ev.writeFloat((float) a);
                    ev.writeFloat((float) b);
                    ev.writeFloat((float) thick);
                    evCount++;
                } catch (IOException e) {
                    // ignore
                }
            }

            public void rainbow(double x1, double y1, double x2, double y2) {
                if (!ready(32)) return;
                try {
                    ev.writeByte(4);
                    ev.writeFloat((float) x1);
                    ev.writeFloat((float) y1);
                    ev.writeFloat((float) x2);
                    ev.writeFloat((float) y2);
                    evCount++;
                } catch (IOException e) {
                    // ignore
                }
            }

            public void death(double[] d) {
                if (!ready(32)) return;
                try {
                    ev.writeByte(5);
                    for (int i = 0; i < 6; i++) ev.writeFloat((float) d[i]);
                    evCount++;
                } catch (IOException e) {
                    // ignore
                }
            }

            private boolean ready(int more) {
                return status == Status.CONNECTED && evBuf.size() + more < 12000 && evCount < 250;
            }
        };
    }

    // ------------------------------------------------------------------ boucle (fil du jeu)

    /** A appeler a chaque image, depuis le fil du jeu. */
    void pump(double dt) {
        String lost = lostReason;
        if (lost != null) {
            lostReason = null;
            boolean was = status != Status.IDLE;
            close();
            if (was) game.onNetLost(lost);
            return;
        }
        byte[] m;
        while ((m = inbox.poll()) != null) {
            try {
                handle(new DataInputStream(new ByteArrayInputStream(m)));
            } catch (IOException e) {
                // message tronque : on l'ignore
            }
        }
        if (status != Status.CONNECTED) return;

        pingAcc += dt;
        if (pingAcc > 2) {
            pingAcc = 0;
            simple(T_PING);
        }
        if (!game.netPlay) return;
        if (game.remote) {
            sendInput();
        } else {
            updatePace();
            snapAcc += dt;
            if (snapAcc >= 0.015) {
                snapAcc = 0;
                sendSnapshot();
            }
        }
    }

    private void sendInput() {
        if (game.paddles == null || game.localIdx >= game.paddles.length) return;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream d = begin(bo, T_INPUT);
            d.writeFloat((float) game.paddles[game.localIdx].pos);
            d.writeInt(lastSeen);
            send(bo.toByteArray());
        } catch (IOException e) {
            // ignore
        }
    }

    private void handle(DataInputStream d) throws IOException {
        int type = d.readUnsignedByte();
        switch (type) {
        case T_HELLO:
            if (d.readInt() != VERSION) {
                close();
                message = "Versions diff\u00e9rentes du jeu : mettez le m\u00eame programme sur les deux ordinateurs";
                return;
            }
            if (status != Status.CONNECTED) {
                status = Status.CONNECTED;
                message = "";
                game.onNetConnected();
                if (host) sendWins();
            }
            break;
        case T_START:
            if (!host) game.startRemote(d.readInt(), d.readUnsignedByte(), d.readUnsignedByte(), d.readUnsignedByte());
            break;
        case T_SNAP:
            if (!host && game.remote) {
                lastSeen = d.readInt();
                hostPace = d.readFloat();
                applySnapshot(d);
            }
            break;
        case T_INPUT:
            if (host) {
                game.remotePos = d.readFloat();
                onAck(d.readInt());
            }
            break;
        case T_ACTION:
            if (host) game.remoteAction();
            break;
        case T_PAUSE:
            if (host) game.remotePause();
            break;
        case T_QUIT:
            if (host) game.remoteQuit();
            break;
        case T_LOBBY:
            if (!host) game.remoteLobby();
            break;
        case T_RESULTS:
            if (!host && game.remote) readResults(d);
            break;
        case T_WINS:
            if (!host) readWins(d);
            break;
        case T_MATCH_END:
            if (!host) {
                java.util.List<int[]> list = new java.util.ArrayList<int[]>();
                for (int n = d.readUnsignedByte(); n > 0; n--) {
                    list.add(new int[] { d.readInt(), d.readInt(), d.readInt(), d.readInt() });
                }
                game.remoteMatchEnd(list);
            }
            break;
        default:
            break; // T_PING et inconnus
        }
    }

    private void readResults(DataInputStream d) throws IOException {
        String title = d.readUTF(), note = d.readUTF();
        int win = d.readUnsignedByte() - 1, mask = d.readUnsignedByte();
        int[] scores = new int[2];
        int[][] pts = new int[2][Paddle.CATS];
        for (int p = 0; p < 2; p++) {
            scores[p] = d.readInt();
            for (int i = 0; i < Paddle.CATS; i++) pts[p][i] = d.readInt();
        }
        readWins(d);
        game.remoteResults(title, note, win, mask, scores, pts);
    }

    private void readWins(DataInputStream d) throws IOException {
        for (int i = 0; i < game.wins.length; i++) game.wins[i] = d.readInt();
    }

    // ------------------------------------------------------------------ images

    private void sendSnapshot() {
        Game g = game;
        if (g.paddles == null || g.paddles.length < 2) return;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(4096);
            DataOutputStream d = begin(bo, T_SNAP);
            d.writeInt(seq + 1);
            d.writeFloat((float) pace);
            d.writeByte(g.state.ordinal());
            d.writeFloat((float) g.shake);
            d.writeFloat((float) g.slowTimer);
            d.writeFloat((float) g.nightTimer);
            d.writeShort(g.goldRemaining);
            for (Paddle p : g.paddles) {
                d.writeFloat((float) p.pos);
                d.writeFloat((float) p.len);
                d.writeByte(p.lives);
                d.writeFloat((float) p.wideTimer);
                d.writeFloat((float) p.shrinkTimer);
                d.writeFloat((float) p.stickyTimer);
                d.writeFloat((float) p.fireTimer);
                d.writeFloat((float) p.wallTimer);
                d.writeFloat((float) p.nobreakTimer);
                d.writeFloat((float) p.ghostTimer);
                d.writeFloat((float) p.starTimer);
                d.writeFloat((float) p.lavaTimer);
                d.writeFloat((float) p.drunkTimer);
                d.writeFloat((float) p.serveTimer);
                d.writeByte(p.serveSecond);
            }
            d.writeShort(g.bricks.size());
            // etat des briques : envoye seulement quand il change (et en entier une fois toutes les 2 s, par securite)
            byte[] bb = new byte[g.bricks.size() * 2];
            int bi = 0;
            for (Brick k : g.bricks) {
                bb[bi++] = (byte) ((k.alive ? 1 : 0) | (k.phaseSolid ? 2 : 0) | (Math.min(3, Math.max(0, k.hp)) << 2));
                bb[bi++] = (byte) Math.min(255, Math.max(0, Math.round(k.frost * 2))); // givre : pas de 0,5 s
            }
            boolean fullBricks = !java.util.Arrays.equals(bb, lastBricks) || snapCount % 120 == 0;
            d.writeBoolean(fullBricks);
            if (fullBricks) d.write(bb);
            for (Brick k : g.bricks) {
                if (k.kind == Brick.Kind.MOVER) {
                    d.writeFloat((float) k.x);
                    d.writeFloat((float) k.y);
                }
            }
            d.writeByte(Math.min(60, g.balls.size()));
            int nb = 0;
            for (Ball b : g.balls) {
                if (nb++ >= 60) break;
                d.writeFloat((float) b.x);
                d.writeFloat((float) b.y);
                d.writeFloat((float) b.dx);
                d.writeFloat((float) b.dy);
                d.writeFloat((float) b.speedNow);
                d.writeByte((b.stuck ? 1 : 0) | (b.owner << 1));
                d.writeFloat((float) b.stickOffset);
            }
            d.writeShort(g.powerUps.size());
            for (PowerUp u : g.powerUps) {
                d.writeByte(u.type.ordinal());
                d.writeFloat((float) u.x);
                d.writeFloat((float) u.y);
                d.writeFloat((float) u.vx);
                d.writeFloat((float) u.vy);
                d.writeFloat((float) u.t);
            }
            d.writeShort(g.ghosts.size());
            for (Ghost o : g.ghosts) {
                d.writeByte(o.owner);
                d.writeFloat((float) o.x);
                d.writeFloat((float) o.y);
                d.writeFloat((float) o.vx);
                d.writeFloat((float) o.vy);
                d.writeFloat((float) o.t);
            }
            d.writeShort(g.stars.size());
            for (Star o : g.stars) {
                d.writeByte(o.owner);
                d.writeFloat((float) o.x);
                d.writeFloat((float) o.y);
                d.writeFloat((float) o.vx);
                d.writeFloat((float) o.vy);
                d.writeFloat((float) o.t);
            }
            d.writeByte(Math.min(12, g.monsters.size()));
            int nmo = 0;
            for (Monster m : g.monsters) {
                if (nmo++ >= 12) break;
                d.writeShort(m.id);
                d.writeByte(m.type);
                d.writeFloat((float) m.x);
                d.writeFloat((float) m.y);
                d.writeFloat((float) m.vx);
                d.writeFloat((float) m.vy);
                d.writeByte(Math.max(0, Math.min(3, m.hp)) | (m.attached ? 4 : 0) | (m.perched ? 8 : 0) | (m.dying >= 0 ? 16 : 0)
                        | (m.held != null ? 32 : 0) | (m.tx + m.ty > 0 ? 64 : 0) | (m.held != null && m.held.owner == 1 ? 128 : 0));
                d.writeByte(m.dx == 0 ? (m.dy > 0 ? 0 : 2) : (m.dx > 0 ? 1 : 3));
            }
            d.writeByte(Math.min(12, g.iceShots.size()));
            int nis = 0;
            for (IceShot o : g.iceShots) {
                if (nis++ >= 12) break;
                d.writeFloat((float) o.x);
                d.writeFloat((float) o.y);
                d.writeFloat((float) o.vx);
                d.writeFloat((float) o.vy);
                d.writeBoolean(o.returned);
            }
            ev.flush();
            d.writeShort(evCount);
            d.write(evBuf.toByteArray());
            if (outbox.size() < 6) { // reseau lent : on saute des images plutot que de s'accumuler
                byte[] msg = bo.toByteArray();
                sentAt[++seq % sentAt.length] = System.nanoTime();
                send(msg);
                lastSnapBytes = msg.length;
                lastBricks = bb;            // seulement si l'image est partie : le delta reste coherent
                snapCount++;
                evBuf.reset();              // les evenements (sons...) d'une image sautee sont gardes pour la suivante
                evCount = 0;
            }
        } catch (IOException e) {
            // ne peut pas arriver (flux en memoire)
        }
    }

    private void applySnapshot(DataInputStream d) throws IOException {
        Game g = game;
        if (g.paddles == null || g.paddles.length < 2 || g.state == Game.State.RESULTS) return;
        int st = d.readUnsignedByte();
        if (st < Game.State.values().length) {
            Game.State s = Game.State.values()[st];
            if (s == Game.State.PLAYING || s == Game.State.PAUSED || s == Game.State.READY) g.state = s;
        }
        g.shake = Math.max(g.shake, d.readFloat());
        g.slowTimer = d.readFloat();
        g.nightTimer = d.readFloat();
        g.goldRemaining = d.readUnsignedShort();
        for (int i = 0; i < 2; i++) {
            Paddle p = g.paddles[i];
            double pos = d.readFloat(), len = d.readFloat();
            if (i != g.localIdx) { // sa propre raquette reste pilotee en local : pas de retard
                p.pos = pos;
                p.len = len;
            }
            p.lives = d.readUnsignedByte();
            p.wideTimer = d.readFloat();
            p.shrinkTimer = d.readFloat();
            p.stickyTimer = d.readFloat();
            p.fireTimer = d.readFloat();
            p.wallTimer = d.readFloat();
            p.nobreakTimer = d.readFloat();
            p.ghostTimer = d.readFloat();
            p.starTimer = d.readFloat();
            p.lavaTimer = d.readFloat();
            p.drunkTimer = d.readFloat();
            p.serveTimer = d.readFloat();
            p.serveSecond = d.readUnsignedByte();
        }
        g.snapAge = 0;
        int nk = d.readUnsignedShort();
        if (nk != g.bricks.size()) return; // niveau different : image ignoree
        boolean full = d.readBoolean();
        if (full) {
            for (Brick k : g.bricks) {
                int f = d.readUnsignedByte();
                int hp = (f >> 2) & 3;
                boolean alive = (f & 1) != 0;
                if (alive && k.alive && hp < k.hp) k.flash = 0.15;
                if (alive != k.alive || (f & 2) != 0 != k.phaseSolid) k.flash = Math.max(k.flash, 0.3);
                k.alive = alive;
                k.phaseSolid = (f & 2) != 0;
                k.hp = hp;
                k.frost = d.readUnsignedByte() / 2.0;
            }
        }
        for (Brick k : g.bricks) {
            if (k.kind == Brick.Kind.MOVER) {
                k.x = d.readFloat();
                k.y = d.readFloat();
            }
        }
        int nb = d.readUnsignedByte();
        while (g.balls.size() > nb) g.balls.remove(g.balls.size() - 1);
        while (g.balls.size() < nb) g.balls.add(new Ball());
        for (int i = 0; i < nb; i++) {
            Ball b = g.balls.get(i);
            double x = d.readFloat(), y = d.readFloat();
            if (Math.hypot(x - b.x, y - b.y) > 60) b.clearTrail();
            b.x = x;
            b.y = y;
            b.dx = d.readFloat();
            b.dy = d.readFloat();
            b.speed = d.readFloat();
            int f = d.readUnsignedByte();
            b.stuck = (f & 1) != 0;
            b.owner = (f >> 1) & 1;
            b.stickOffset = d.readFloat();
        }
        g.powerUps.clear();
        int np = d.readUnsignedShort();
        PowerUp.Type[] types = PowerUp.Type.values();
        for (int i = 0; i < np; i++) {
            PowerUp.Type t = types[Math.min(types.length - 1, d.readUnsignedByte())];
            PowerUp u = new PowerUp(t, d.readFloat(), d.readFloat());
            u.vx = d.readFloat();
            u.vy = d.readFloat();
            u.t = d.readFloat();
            g.powerUps.add(u);
        }
        g.ghosts.clear();
        int ng = d.readUnsignedShort();
        for (int i = 0; i < ng; i++) {
            int o = d.readUnsignedByte();
            Ghost gh = new Ghost(o & 1, d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat());
            gh.t = d.readFloat();
            g.ghosts.add(gh);
        }
        g.stars.clear();
        int ns = d.readUnsignedShort();
        for (int i = 0; i < ns; i++) {
            int o = d.readUnsignedByte();
            Star s = new Star(o & 1, d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat());
            s.t = d.readFloat();
            g.stars.add(s);
        }
        int nmo = d.readUnsignedByte();
        java.util.Set<Integer> seen = new java.util.HashSet<Integer>();
        for (int i = 0; i < nmo; i++) {
            int id = d.readUnsignedShort(), type = d.readUnsignedByte();
            double x = d.readFloat(), y = d.readFloat(), vx = d.readFloat(), vy = d.readFloat();
            int f = d.readUnsignedByte(), di = d.readUnsignedByte();
            seen.add(id);
            Monster m = null;
            for (Monster o : g.monsters) {
                if (o.id == id) {
                    m = o;
                    break;
                }
            }
            if (m == null) {
                m = new Monster();
                m.id = id;
                m.type = type;
                m.hp = f & 3;
                m.x = x;
                m.y = y;
                m.drawX = x;
                m.drawY = y;
                g.monsters.add(m);
            }
            int hp = f & 3;
            if (hp < m.hp) { // il a pris un coup : animation d'ecrasement dans le sens de son recul
                double l = Math.hypot(vx, vy);
                m.hitT = 0;
                m.hitAx = l > 1 ? vx / l : 0;
                m.hitAy = l > 1 ? vy / l : -1;
            }
            m.hp = hp;
            m.x = x;
            m.y = y;
            m.vx = vx;
            m.vy = vy;
            m.attached = (f & 4) != 0;
            m.perched = (f & 8) != 0;
            if ((f & 16) != 0 && m.dying < 0) m.dying = 0;
            if ((f & 32) != 0) {
                if (m.held == null) {
                    m.held = new Ball();
                    m.gulpT = 0;
                }
                m.held.owner = (f & 128) != 0 ? 1 : 0;
            } else {
                m.held = null;
            }
            int sgn = (f & 64) != 0 ? 1 : -1;
            m.dx = di == 1 ? 1 : (di == 3 ? -1 : 0);
            m.dy = di == 0 ? 1 : (di == 2 ? -1 : 0);
            m.tx = m.dy != 0 ? sgn : 0;
            m.ty = m.dx != 0 ? sgn : 0;
        }
        for (int i = g.monsters.size() - 1; i >= 0; i--) {
            if (!seen.contains(g.monsters.get(i).id)) g.monsters.remove(i);
        }
        g.iceShots.clear();
        int nis = d.readUnsignedByte();
        for (int i = 0; i < nis; i++) {
            IceShot o = new IceShot(d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat());
            o.returned = d.readBoolean();
            g.iceShots.add(o);
        }
        int ne = d.readUnsignedShort();
        for (int i = 0; i < ne; i++) {
            int et = d.readUnsignedByte();
            switch (et) {
            case 1: {
                int o = d.readUnsignedByte();
                if (o < Sfx.values().length) g.playLocal(Sfx.values()[o]);
                break;
            }
            case 2:
                g.spawn(d.readFloat(), d.readFloat(), d.readUnsignedByte(), d.readShort(), d.readShort());
                break;
            case 3:
                g.beams.add(new Beam(d.readBoolean(), d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat()));
                break;
            case 4:
                g.rainbows.add(new Rainbow(d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat()));
                break;
            case 5:
                g.deaths.add(new double[] { d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat() });
                break;
            default:
                return;
            }
        }
    }
}
