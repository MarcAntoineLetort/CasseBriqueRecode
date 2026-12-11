package cassebrique;

import java.util.ArrayList;
import java.util.List;

/**
 * Comportement des monstres extraterrestres liberes par les briques "animal". Aucune dependance a JavaFX.
 * Planeur : descend en planant et se pose sur les briques. Acrobate : grimpe partout sur les briques (comme un gecko).
 * Glouton : comme l'acrobate, mais avale les balles. Virevoltant : vole doucement dans tout le niveau.
 */
final class Monsters {
    static final double R = 11;           // rayon d'un monstre
    static final int MAX = 8;             // nombre maximum a l'ecran
    private static final double GRAVITY = 560, TERMINAL = 460;
    private static final double HOLD_TIME = 2.0;

    private final Game g;
    private int nextId = 1;

    Monsters(Game g) {
        this.g = g;
    }

    void reset() {
        g.monsters.clear();
        nextId = 1;
    }

    // ------------------------------------------------------------------ apparition

    /** Une brique animal vient d'etre cassee : un monstre au hasard en sort. */
    void spawn(Brick k) {
        if (g.monsters.size() >= MAX) return;
        Monster m = new Monster();
        m.id = nextId++;
        m.type = g.rnd.nextInt(4);
        m.x = k.x + k.w / 2;
        m.y = k.y + k.h / 2;
        m.vx = (g.rnd.nextDouble() - 0.5) * 50;
        m.vy = -70;
        m.heading = g.rnd.nextDouble() * Math.PI * 2;
        m.drawX = m.x;
        m.drawY = m.y;
        m.aiT = 0.8 + g.rnd.nextDouble();
        m.tx = g.rnd.nextBoolean() ? 1 : -1;
        m.stun = 0.25;
        if (m.type == Monster.CLIMBER || m.type == Monster.GLUTTON) hangOnBrickAbove(m);
        g.monsters.add(m);
        g.spawn(m.x, m.y, 12, 150, 170);
        g.play(Sfx.MONSTER_SPAWN);
    }

    /**
     * Acrobate / glouton : s'il n'y a aucune brique sous lui, il s'accroche des l'apparition a la face
     * inferieure de la brique la plus proche au-dessus de lui (au lieu de tomber tout de suite).
     */
    private void hangOnBrickAbove(Monster m) {
        double reach = R * 0.6;
        Brick above = null;
        for (Brick k : g.bricks) {
            if (!k.isSolid() || m.x < k.x - reach || m.x > k.x + k.w + reach) continue;
            if (k.y + k.h > m.y + 2) { // pas au-dessus : s'il y a une brique dessous, il retombera dessus comme avant
                if (k.y >= m.y - 2) return;
                continue;
            }
            if (above == null || k.y + k.h > above.y + above.h) above = k;
        }
        if (above == null) return;
        double hx = Game.clamp(m.x, above.x + R, above.x + above.w - R);
        if (above.w < 2 * R) hx = above.x + above.w / 2;
        double hy = above.y + above.h + R + 0.5;
        if (!free(hx, hy)) return;
        m.x = hx;
        m.y = hy;
        m.drawX = hx;
        m.drawY = hy;
        m.attached = true;
        m.support = above;
        m.dx = 0;
        m.dy = -1;                  // les pattes pointent vers la brique, au-dessus de lui
        m.tx = g.rnd.nextBoolean() ? 1 : -1;
        m.ty = 0;
        m.vx = 0;
        m.vy = 0;
        m.stun = 0;
        m.visAng = Math.PI;         // deja tete en bas : pas de rotation a l'apparition
        snap(m);
    }

    boolean holdsBall(int owner) {
        for (Monster m : g.monsters) {
            if (m.held != null && (owner < 0 || m.held.owner == owner)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ mise a jour

    void update(double dt) {
        List<Monster> ms = g.monsters;
        for (int i = ms.size() - 1; i >= 0; i--) {
            Monster m = ms.get(i);
            m.anim += dt;
            if (m.popT < 1) m.popT = Math.min(1, m.popT + dt * 4);
            m.hitT += dt;
            m.gulpT += dt;
            m.hurtCd -= dt;
            m.stun -= dt;
            m.tpCd -= dt;
            m.eatCd -= dt;
            m.jumpGrace -= dt;
            if (m.dying >= 0) {
                m.dying += dt;
                if (m.dying >= Monster.DIE_TIME) ms.remove(i);
                continue;
            }
            step(m, dt);
            m.smooth(dt);
            if (m.dying >= 0) continue; // mort pendant le pas
            if (m.y > Game.H + 30 || m.x < -40 || m.x > Game.W + 40) { // tombe hors de l'ecran : disparait
                if (m.held != null) spit(m, false);
                ms.remove(i);
            }
        }
    }

    private void step(Monster m, double dt) {
        switch (m.type) {
        case Monster.FLITTER:
            flit(m, dt);
            break;
        case Monster.GLIDER:
            glide(m, dt);
            break;
        default:
            crawl(m, dt);
            break;
        }
        if (m.type == Monster.GLUTTON && m.held != null) {
            m.holdT += dt;
            if (m.holdT >= HOLD_TIME) spit(m, true);
        }
        teleport(m);
    }

    // ------------------------------------------------------------------ deplacements

    private void freeMove(Monster m, double dt) {
        m.vy = Math.min(TERMINAL, m.vy + GRAVITY * dt);
        m.vx *= 1 - Math.min(1, dt * 0.6);
        m.x += m.vx * dt;
        m.y += m.vy * dt;
        int mask = resolve(m);
        bounds(m, true);
        if ((mask & 1) != 0 && m.stun <= 0 && m.jumpGrace <= 0) { // se pose sur le dessus d'une brique : il s'y accroche
            m.attached = true;
            m.dx = 0;
            m.dy = 1;
            m.tx = g.rnd.nextBoolean() ? 1 : -1;
            m.ty = 0;
            m.vx = 0;
            m.vy = 0;
            snap(m);
        } else if ((mask & 1) != 0) {
            m.vx *= 0.9; // etourdi au sol : il glisse
        }
    }

    private void glide(Monster m, double dt) {
        if (m.perched) {
            Brick p = m.perch;
            if (p == null || !p.isSolid()) { // la brique a disparu : il repart
                m.perched = false;
            } else {
                m.x += p.x - m.px;
                m.px = p.x;
                m.y = p.y - R - 0.2;
                return;
            }
        }
        double tvx = Math.sin(m.anim * 1.1 + m.id) * 26, tvy = 34 + 10 * Math.sin(m.anim * 2.3);
        double k = Math.min(1, dt * 2.2);
        m.vx += (tvx - m.vx) * k;
        m.vy += (tvy - m.vy) * k;
        m.x += m.vx * dt;
        m.y += m.vy * dt;
        int mask = resolve(m);
        bounds(m, false);
        if ((mask & 1) != 0 && m.support != null && m.stun <= 0) { // se pose
            m.perched = true;
            m.perch = m.support;
            m.px = m.perch.x;
            m.vx = 0;
            m.vy = 0;
        }
    }

    private void flit(Monster m, double dt) {
        m.heading += (Math.sin(m.anim * 0.8 + m.id * 1.7) * 1.4 + Math.sin(m.anim * 2.1 + m.id) * 0.9) * dt;
        double minX = g.twoPlayer ? 90 : 25, maxX = g.twoPlayer ? Game.W - 90 : Game.W - 25;
        double minY = Game.TOP + 25, maxY = g.twoPlayer ? Game.H - 25 : Game.H - 150;
        if (m.x < minX || m.x > maxX || m.y < minY || m.y > maxY) { // ramene doucement vers le centre
            double want = Math.atan2((minY + maxY) / 2 - m.y, Game.W / 2 - m.x);
            double d = Math.atan2(Math.sin(want - m.heading), Math.cos(want - m.heading));
            m.heading += d * Math.min(1, dt * 3);
        }
        double k = Math.min(1, dt * 2.5);
        m.vx += (Math.cos(m.heading) * 58 - m.vx) * k;
        m.vy += (Math.sin(m.heading) * 46 - m.vy) * k;
        m.x += m.vx * dt;
        m.y += m.vy * dt;
        m.y = Game.clamp(m.y, minY - 20, Game.H);
        if (!g.twoPlayer) m.x = Game.clamp(m.x, R, Game.W - R);
    }

    private void crawl(Monster m, double dt) {
        if (!m.attached) {
            freeMove(m, dt);
            return;
        }
        m.aiT -= dt;
        if (m.aiT <= 0) decide(m);
        if (m.pauseT > 0) {
            m.pauseT -= dt;
            return;
        }
        double sp = m.type == Monster.CLIMBER ? 46 : 34;
        double ox = m.x, oy = m.y; // etat appuye du pas precedent (pour revenir en arriere au bord d'une brique)
        int odx = m.dx, ody = m.dy, otx = m.tx, oty = m.ty;
        m.x += m.tx * sp * dt;
        m.y += m.ty * sp * dt;
        if (solidAt(m.x + m.tx * (R + 2), m.y + m.ty * (R + 2))) { // coin rentrant : il monte sur la paroi
            int ndx = m.tx, ndy = m.ty, ntx = -m.dx, nty = -m.dy;
            m.dx = ndx;
            m.dy = ndy;
            m.tx = ntx;
            m.ty = nty;
        }
        Brick sup = supportBrick(m);
        if (sup == null) {
            if (m.support != null && !m.support.isSolid()) { // la brique sous ses pattes a disparu : il tombe
                m.attached = false;
                m.jumpGrace = 0.1;
                return;
            }
            // bord d'une brique : on revient a la position appuyee, puis il fait demi-tour, saute vers une autre brique
            // ou contourne le coin (escalade) ; il ne tombe plus que si rien ne lui est possible
            m.x = ox;
            m.y = oy;
            m.dx = odx;
            m.dy = ody;
            m.tx = otx;
            m.ty = oty;
            Brick b = supportBrick(m);
            if (b == null) { // ne devrait pas arriver : plus d'appui du tout
                m.attached = false;
                m.jumpGrace = 0.1;
                return;
            }
            double r = g.rnd.nextDouble();
            if (r < EDGE_TURN) {
                turnBack(m);
            } else if (r < EDGE_TURN + EDGE_JUMP && tryJump(m, true)) {
                return;
            } else if (!wrapCorner(m, b)) {
                turnBack(m);
            }
            sup = supportBrick(m);
            if (sup == null) sup = b;
        }
        m.support = sup;
        snap(m);
        resolve(m);
        bounds(m, false);
    }

    private static final double EDGE_TURN = 0.25, EDGE_JUMP = 0.15; // au bord d'une brique : demi-tour / saut (sinon escalade)

    private void turnBack(Monster m) {
        m.tx = -m.tx;
        m.ty = -m.ty;
        m.aiT = Math.max(m.aiT, 0.8 + g.rnd.nextDouble()); // on ne le laisse pas rebrousser chemin aussitot
    }

    /**
     * Contourne le coin de la brique sur laquelle il marche : il passe de la face qu'il parcourait a la face voisine
     * (dessus -> cote -> dessous...). La position est calculee d'apres la geometrie reelle de la brique.
     */
    private boolean wrapCorner(Monster m, Brick b) {
        double nx, ny;
        if (m.dx == 0) { // il marche sur le dessus ou le dessous : la nouvelle face est le bout de la brique
            double edge = m.tx > 0 ? b.x + b.w : b.x, face = m.dy > 0 ? b.y : b.y + b.h;
            nx = edge + m.tx * R;
            ny = face + m.dy * 4;
        } else {         // il marche sur un flanc : la nouvelle face est le dessus ou le dessous
            double edge = m.ty > 0 ? b.y + b.h : b.y, face = m.dx > 0 ? b.x : b.x + b.w;
            nx = face + m.dx * 4;
            ny = edge + m.ty * R;
        }
        int ndx = -m.tx, ndy = -m.ty, ntx = m.dx, nty = m.dy;
        double sx = m.x, sy = m.y;
        int sdx = m.dx, sdy = m.dy, stx = m.tx, sty = m.ty;
        m.x = nx;
        m.y = ny;
        m.dx = ndx;
        m.dy = ndy;
        m.tx = ntx;
        m.ty = nty;
        if (supportBrick(m) != null && free(m.x, m.y)) return true;
        m.x = sx; // coin impossible (une autre brique gene, bord de l'ecran...) : on annule
        m.y = sy;
        m.dx = sdx;
        m.dy = sdy;
        m.tx = stx;
        m.ty = sty;
        return false;
    }

    /** Saute vers une autre brique, mais seulement si une trajectoire calculee l'y fait atterrir. */
    private boolean tryJump(Monster m, boolean forward) {
        Brick cur = supportBrick(m);
        double[] ns = { 150, 210, 270 };
        double[] tcs = forward ? new double[] { 60, 100, 140, 180, 230 } : new double[] { -120, -60, 0, 60, 120, 180 };
        List<double[]> ok = new ArrayList<double[]>();
        for (double n : ns) {
            for (double tc : tcs) {
                double vx = -m.dx * n + m.tx * tc, vy = -m.dy * n + m.ty * tc;
                if (landing(m, vx, vy, cur) != null) ok.add(new double[] { vx, vy });
            }
        }
        if (ok.isEmpty()) return false;
        double[] v = ok.get(g.rnd.nextInt(ok.size()));
        m.attached = false;
        m.jumpGrace = 0.3;
        m.vx = v[0];
        m.vy = v[1];
        return true;
    }

    /** Simule un saut (memes lois que freeMove) et renvoie la brique, autre que `from`, sur le dessus de laquelle il se poserait. */
    private Brick landing(Monster m, double vx, double vy, Brick from) {
        double x = m.x, y = m.y, dt = 1.0 / 30;
        for (int i = 1; i <= 100; i++) {
            vy = Math.min(TERMINAL, vy + GRAVITY * dt);
            vx *= 1 - Math.min(1, dt * 0.6);
            x += vx * dt;
            y += vy * dt;
            if (!g.twoPlayer) x = Game.clamp(x, R, Game.W - R);
            if (y < Game.TOP + R) {
                y = Game.TOP + R;
                if (vy < 0) vy = 0;
            }
            if (x < -30 || x > Game.W + 30 || y > Game.H) return null;
            for (Brick k : g.bricks) {
                if (!k.isSolid()) continue;
                double cx = Game.clamp(x, k.x, k.x + k.w), cy = Game.clamp(y, k.y, k.y + k.h);
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) >= (R - 0.5) * (R - 0.5)) continue;
                if (k == from && i * dt < 0.3) continue;             // il quitte sa propre brique
                if (vy > 0 && y < k.y + 2 && k != from && i * dt >= 0.3) return k; // se pose sur le dessus d'une autre brique
                return null;                                          // heurte un flanc ou le dessous : atterrissage incertain
            }
        }
        return null;
    }

    private void decide(Monster m) {
        m.aiT = 1.2 + g.rnd.nextDouble() * 3;
        double r = g.rnd.nextDouble();
        if (r < 0.30) {
            m.tx = -m.tx;
            m.ty = -m.ty;
        } else if (r < 0.50) {
            m.pauseT = 0.5 + g.rnd.nextDouble() * 0.8;
        } else if (r < (m.type == Monster.CLIMBER ? 0.64 : 0.55)) { // petit saut vers une autre brique, seulement s'il y atterrit
            if (!tryJump(m, false)) m.pauseT = 0.4 + g.rnd.nextDouble() * 0.4;
        }
    }

    /** Murs de la zone de jeu (solo : cotes ; toujours : plafond). */
    private void bounds(Monster m, boolean bounce) {
        if (!g.twoPlayer) {
            if (m.x < R) {
                m.x = R;
                if (m.vx < 0) m.vx = bounce ? -m.vx * 0.3 : 0;
                if (m.attached) {
                    m.tx = Math.abs(m.tx);
                }
            } else if (m.x > Game.W - R) {
                m.x = Game.W - R;
                if (m.vx > 0) m.vx = bounce ? -m.vx * 0.3 : 0;
                if (m.attached) {
                    m.tx = -Math.abs(m.tx);
                }
            }
        }
        if (m.y < Game.TOP + R) {
            m.y = Game.TOP + R;
            if (m.vy < 0) m.vy = 0;
            if (m.attached) {
                m.ty = Math.abs(m.ty);
            }
        }
    }

    // ------------------------------------------------------------------ briques

    private boolean solidAt(double x, double y) {
        for (Brick k : g.bricks) {
            if (k.isSolid() && x >= k.x && x <= k.x + k.w && y >= k.y && y <= k.y + k.h) return true;
        }
        return false;
    }

    private Brick brickAt(double x, double y) {
        for (Brick k : g.bricks) {
            if (k.isSolid() && x >= k.x && x <= k.x + k.w && y >= k.y && y <= k.y + k.h) return k;
        }
        return null;
    }

    /** Brique sur laquelle il est accroche (trois points d'appui : les joints entre briques ne comptent pas comme du vide). */
    private Brick supportBrick(Monster m) {
        double bx = m.x + m.dx * (R + 3), by = m.y + m.dy * (R + 3);
        for (int s = 0; s <= 2; s++) {
            double o = s == 0 ? 0 : (s == 1 ? 6 : -6);
            Brick k = brickAt(bx + m.tx * o, by + m.ty * o);
            if (k != null) return k;
        }
        return null;
    }

    /**
     * Vrai si l'un des trois points d'appui (centre, et 6 px de part et d'autre le long de la surface) est dans une brique.
     * Comme pour supportBrick, les joints de 4 px entre deux briques ne comptent pas comme du vide.
     */
    private boolean solidNear(Monster m, double x, double y) {
        return solidAt(x, y) || solidAt(x + m.tx * 6, y + m.ty * 6) || solidAt(x - m.tx * 6, y - m.ty * 6);
    }

    /** Colle le monstre a la surface : il en est a une distance de R. */
    private void snap(Monster m) {
        // on sonde avec les trois points d'appui : au-dessus d'un joint entre deux briques, un seul point au centre
        // le croirait dans le vide et l'enfoncerait dans l'interstice (d'ou un surplace saccade a chaque jonction)
        for (int i = 0; i < 24 && !solidNear(m, m.x + m.dx * (R + 1), m.y + m.dy * (R + 1)); i++) {
            m.x += m.dx * 0.5;
            m.y += m.dy * 0.5;
        }
        for (int i = 0; i < 24 && solidNear(m, m.x + m.dx * (R - 1), m.y + m.dy * (R - 1)); i++) {
            m.x -= m.dx * 0.5;
            m.y -= m.dy * 0.5;
        }
    }

    /** Pousse le monstre hors des briques. Masque : 1 = pose sur le dessus, 2 = plafond, 4 = cote. */
    private int resolve(Monster m) {
        int mask = 0;
        m.support = null;
        for (Brick k : g.bricks) {
            if (!k.isSolid()) continue;
            if (m.x + R < k.x || m.x - R > k.x + k.w || m.y + R < k.y || m.y - R > k.y + k.h) continue;
            double cx = Game.clamp(m.x, k.x, k.x + k.w), cy = Game.clamp(m.y, k.y, k.y + k.h);
            double ddx = m.x - cx, ddy = m.y - cy, d2 = ddx * ddx + ddy * ddy;
            if (d2 >= R * R) continue;
            double nx, ny, pen;
            if (d2 > 1e-9) {
                double d = Math.sqrt(d2);
                nx = ddx / d;
                ny = ddy / d;
                pen = R - d;
            } else { // centre dans la brique : on sort par le cote le moins profond
                double l = m.x - k.x, r = k.x + k.w - m.x, t = m.y - k.y, b = k.y + k.h - m.y;
                double mn = Math.min(Math.min(l, r), Math.min(t, b));
                nx = 0;
                ny = 0;
                if (mn == t) { ny = -1; pen = t + R; }
                else if (mn == b) { ny = 1; pen = b + R; }
                else if (mn == l) { nx = -1; pen = l + R; }
                else { nx = 1; pen = r + R; }
            }
            m.x += nx * pen;
            m.y += ny * pen;
            if (ny < -0.6) {
                mask |= 1;
                if (m.vy > 0) m.vy = 0;
                m.support = k;
            } else if (ny > 0.6) {
                mask |= 2;
                if (m.vy < 0) m.vy = 0;
            } else {
                mask |= 4;
                if (nx * m.vx < 0) m.vx = 0;
            }
        }
        return mask;
    }

    /** Une brique vient d'apparaitre (bouton, brique du temps) : les monstres dessous sont pousses, ou meurent s'il n'y a pas de place. */
    void brickAppeared(Brick k) {
        for (Monster m : g.monsters) {
            if (m.dying >= 0) continue;
            double cx = Game.clamp(m.x, k.x, k.x + k.w), cy = Game.clamp(m.y, k.y, k.y + k.h);
            double dx = m.x - cx, dy = m.y - cy;
            if (dx * dx + dy * dy >= R * R) continue;
            double my = Game.clamp(m.y, k.y, k.y + k.h), mx = Game.clamp(m.x, k.x, k.x + k.w);
            double[][] cand = { { k.x - R - 1, my }, { k.x + k.w + R + 1, my }, { mx, k.y - R - 1 }, { mx, k.y + k.h + R + 1 } };
            double best = 1e18, bx = 0, by = 0;
            for (double[] c : cand) {
                if (!free(c[0], c[1])) continue;
                double d = (c[0] - m.x) * (c[0] - m.x) + (c[1] - m.y) * (c[1] - m.y);
                if (d < best) {
                    best = d;
                    bx = c[0];
                    by = c[1];
                }
            }
            if (best >= 1e17) { // aucun espace libre autour : il perd toutes ses vies
                m.hp = 0;
                die(m);
                continue;
            }
            m.x = bx;
            m.y = by;
            m.attached = false;
            m.perched = false;
            m.vx = 0;
            m.vy = 0;
            m.jumpGrace = 0.3;
            m.hurtCd = 0;
            hit(m, 0, -1, 0.25, false);
        }
    }

    private boolean free(double x, double y) {
        if (x < R * 0.5 || x > Game.W - R * 0.5 || y < Game.TOP + R * 0.5 || y > Game.H) return false;
        for (Brick k : g.bricks) {
            if (!k.isSolid()) continue;
            double cx = Game.clamp(x, k.x, k.x + k.w), cy = Game.clamp(y, k.y, k.y + k.h);
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) < (R - 0.5) * (R - 0.5)) return false;
        }
        return true;
    }

    private void teleport(Monster m) {
        if (m.tpCd > 0 || m.dying >= 0) return;
        for (Brick t : g.bricks) {
            if (t.kind != Brick.Kind.TELEPORT) continue;
            double cx = t.x + t.w / 2, cy = t.y + t.h / 2;
            if (Math.abs(m.x - cx) < t.w / 2 && Math.abs(m.y - cy) < t.h / 2) {
                List<Brick> others = new ArrayList<Brick>();
                for (Brick o : g.bricks) {
                    if (o != t && o.kind == Brick.Kind.TELEPORT) others.add(o);
                }
                if (others.isEmpty()) return;
                Brick d = others.get(g.rnd.nextInt(others.size()));
                g.spawn(cx, cy, 10, 285, 160);
                m.x = d.x + d.w / 2;
                m.y = d.y + d.h / 2;
                m.attached = false;
                m.perched = false;
                m.tpCd = 0.7;
                m.jumpGrace = 0.2;
                g.spawn(m.x, m.y, 10, 285, 160);
                g.play(Sfx.TELEPORT);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ coups, mort

    /**
     * Le monstre perd une vie, est repousse dans le sens (ax, ay) et s'ecrase sous le coup.
     * knock = false : pas de recul (monstre repositionne, crachat...).
     */
    boolean hit(Monster m, double ax, double ay, double cooldown, boolean knock) {
        if (m.dying >= 0 || m.hurtCd > 0) return false;
        m.hurtCd = cooldown;
        m.hp--;
        m.hitT = 0;
        double l = Math.hypot(ax, ay);
        if (l < 1e-6) {
            ax = 0;
            ay = -1;
            l = 1;
        }
        m.hitAx = ax / l;
        m.hitAy = ay / l;
        if (knock) {
            m.attached = false;
            m.perched = false;
            m.vx += m.hitAx * 200;
            m.vy += m.hitAy * 200 - (m.type == Monster.FLITTER ? 0 : 50);
            m.stun = 0.35;
            m.jumpGrace = 0.4;
        }
        g.spawn(m.x, m.y, 7, hue(m.type), 190);
        g.shake = Math.max(g.shake, 2);
        g.play(Sfx.MONSTER_HIT);
        if (m.hp <= 0) die(m);
        return true;
    }

    static double hue(int type) {
        switch (type) {
        case Monster.GLIDER: return 185;
        case Monster.CLIMBER: return 95;
        case Monster.GLUTTON: return 330;
        default: return 38;
        }
    }

    private void die(Monster m) {
        m.hp = 0;
        m.dying = 0;
        m.vx = 0;
        m.vy = 0;
        m.attached = false;
        m.perched = false;
        if (m.held != null) spit(m, false); // il relache la balle en mourant
        g.spawn(m.x, m.y, 14, 275, 200);
        g.play(Sfx.MONSTER_DIE);
    }

    /** Degats de zone (explosion, foudre, roche...) : tout monstre dont le centre est dans le rectangle perd une vie. */
    void damageRect(double x0, double y0, double x1, double y1, double cx, double cy) {
        for (Monster m : g.monsters) {
            if (m.dying >= 0) continue;
            if (m.x >= x0 - R * 0.5 && m.x <= x1 + R * 0.5 && m.y >= y0 - R * 0.5 && m.y <= y1 + R * 0.5) {
                hit(m, m.x - cx, m.y - cy, 0.3, true);
            }
        }
    }

    /** Projectile (fantome, etoile) : renvoie vrai s'il touche un monstre. */
    boolean projectileHit(double x, double y, double r, double vx, double vy) {
        for (Monster m : g.monsters) {
            if (m.dying >= 0) continue;
            double dx = x - m.x, dy = y - m.y, rr = r + R;
            if (dx * dx + dy * dy < rr * rr) {
                hit(m, vx, vy, 0.2, true);
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ balles

    /** La balle rebondit sur un monstre (qui perd une vie), ou est avalee par un glouton. Renvoie vrai si elle a touche. */
    boolean ballCollide(Ball b) {
        for (Monster m : g.monsters) {
            if (m.dying >= 0 || m.popT < 1) continue;
            double dx = b.x - m.x, dy = b.y - m.y, rr = R + Game.BALL_R, d2 = dx * dx + dy * dy;
            if (m.type == Monster.GLUTTON && m.held == null && m.eatCd <= 0 && m.stun <= 0 && !b.stuck
                    && d2 < (rr + 10) * (rr + 10)) {
                eat(m, b);
                return true;
            }
            if (d2 >= rr * rr) continue;
            double d = Math.sqrt(d2), nx = d > 1e-6 ? dx / d : 0, ny = d > 1e-6 ? dy / d : -1;
            double ix = b.dx, iy = b.dy;
            b.x = m.x + nx * (rr + 0.01);
            b.y = m.y + ny * (rr + 0.01);
            double dot = b.dx * nx + b.dy * ny;
            if (dot < 0) {
                b.dx -= 2 * dot * nx;
                b.dy -= 2 * dot * ny;
            }
            g.fixDirection(b);
            Paddle owner = g.paddles[Math.min(b.owner, g.paddles.length - 1)];
            if (owner.nobreakTimer > 0) { // balle inoffensive : rebondit et pousse un peu, sans degat
                m.vx += ix * 50;
                m.vy += iy * 50;
                g.play(Sfx.WALL);
            } else {
                hit(m, ix, iy, 0.18, true);
            }
            return true;
        }
        return false;
    }

    private void eat(Monster m, Ball b) {
        b.dead = true; // retiree du jeu par la boucle principale, sans compter comme une balle perdue
        b.eaten = true;
        m.held = b;
        m.holdT = 0;
        m.gulpT = 0;
        g.spawn(m.x, m.y, 8, 330, 150);
        g.play(Sfx.GULP);
    }

    /** Le glouton recrache la balle dans une direction au hasard. hurt : il en perd une vie. */
    private void spit(Monster m, boolean hurt) {
        Ball b = m.held;
        if (b == null) return;
        m.held = null;
        m.holdT = 0;
        m.eatCd = 1.2;
        double a = g.rnd.nextDouble() * Math.PI * 2;
        b.dx = Math.cos(a);
        b.dy = Math.sin(a);
        b.x = Game.clamp(m.x + b.dx * (R + Game.BALL_R + 3), Game.BALL_R, Game.W - Game.BALL_R);
        b.y = Game.clamp(m.y + b.dy * (R + Game.BALL_R + 3), Game.TOP + Game.BALL_R, Game.H - Game.BALL_R);
        b.dead = false;
        b.eaten = false;
        b.stuck = false;
        b.clearTrail();
        g.fixDirection(b);
        g.balls.add(b);
        g.releaseMulti(b); // multi-balles ramasses pendant qu'elle etait avalee
        g.spawn(b.x, b.y, 8, 330, 170);
        g.play(Sfx.LAUNCH);
        if (hurt) {
            m.hurtCd = 0;
            hit(m, -b.dx, -b.dy, 0.1, true);
        }
    }
}
