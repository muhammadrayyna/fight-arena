package app.fighter;

import java.util.ArrayList;
import java.util.List;

/** Logika satu petarung (tanpa Android, bisa diuji di JVM). Satuan: piksel virtual, y = tinggi di atas tanah. */
public class Fighter {
    public static final int IDLE = 0, WALK = 1, JUMP = 2, PUNCH = 3, KICK = 4, SKILL = 5, BLOCK = 6, HURT = 7, KO = 8, WIN = 9;
    public static final String[] NAMES = {"IDLE", "WALK", "JUMP", "PUNCH", "KICK", "SKILL", "BLOCK", "HURT", "KO", "WIN"};
    public static final int B_LEFT = 1, B_RIGHT = 2, B_JUMP = 4, B_PUNCH = 8, B_KICK = 16, B_SKILL = 32, B_BLOCK = 64;

    public static final float SPEED = 300f, JUMP_V = 1000f, GRAV = 2700f;
    public static final float PUNCH_T = 0.36f, KICK_T = 0.52f, SKILL_T = 0.72f, HURT_T = 0.42f, SKILL_CD = 1.2f;
    public static final float WAVE_SPEED = 760f, WAVE_LIFE = 1.4f, WAVE_SPAWN = 0.24f;

    public static class Proj {
        public float x, y, vx, t;
        public boolean right;
    }

    public float x, y, vx, vy, stateT, hp = 100f, maxHp = 100f, skillCd, walkT, hitFlash, landT = 9f;
    public boolean right = true, skillSpawned;
    public int state = IDLE;
    public float minX = 120f, maxX = 2000f;
    public final List<Proj> projs = new ArrayList<Proj>();

    public Fighter(float x) {
        this.x = x;
    }

    private void setState(int s) {
        state = s;
        stateT = 0f;
    }

    public boolean grounded() {
        return y <= 0.001f && vy <= 0f;
    }

    public void reset(float nx) {
        x = nx;
        y = 0;
        vx = 0;
        vy = 0;
        hp = maxHp;
        skillCd = 0;
        projs.clear();
        right = true;
        landT = 9f;
        setState(IDLE);
    }

    public void knockOut() {
        hp = 0;
        vx = right ? -140f : 140f;
        setState(KO);
    }

    public void win() {
        if (state == KO) return;
        vx = 0;
        setState(WIN);
    }

    public void testHurt() {
        takeHit(10f, !right);
    }

    /** Terkena serangan dari arah tertentu. Kembalikan true bila diblok. */
    public boolean takeHit(float dmg, boolean fromRight) {
        if (state == KO || state == WIN) return false;
        boolean facingAttacker = (fromRight == right);
        if (state == BLOCK && facingAttacker) {
            hp = Math.max(1f, hp - dmg * 0.1f);
            vx = fromRight ? -90f : 90f;
            hitFlash = 0.08f;
            return true;
        }
        hp = Math.max(0f, hp - dmg);
        vx = fromRight ? -260f : 260f;
        if (y > 0) vy = Math.max(vy, 300f);
        hitFlash = 0.12f;
        setState(HURT);
        return false;
    }

    private void start(int s) {
        vx = 0;
        skillSpawned = false;
        setState(s);
        if (s == SKILL) skillCd = SKILL_CD;
    }

    public void update(float dt, int held, int edge) {
        stateT += dt;
        landT += dt;
        if (skillCd > 0) skillCd -= dt;
        if (hitFlash > 0) hitFlash -= dt;
        int dir = ((held & B_RIGHT) != 0 ? 1 : 0) - ((held & B_LEFT) != 0 ? 1 : 0);
        float face = right ? 1f : -1f;
        switch (state) {
            case IDLE:
            case WALK:
                if ((edge & B_JUMP) != 0) {
                    vy = JUMP_V;
                    setState(JUMP);
                    break;
                }
                if ((edge & B_SKILL) != 0 && skillCd <= 0) { start(SKILL); break; }
                if ((edge & B_KICK) != 0) { start(KICK); break; }
                if ((edge & B_PUNCH) != 0) { start(PUNCH); break; }
                if ((held & B_BLOCK) != 0) { start(BLOCK); break; }
                if (dir != 0) {
                    right = dir > 0;
                    vx = dir * SPEED;
                    if (state != WALK) { setState(WALK); walkT = 0f; }
                    walkT += dt;
                } else {
                    vx = 0f;
                    if (state != IDLE) setState(IDLE);
                }
                break;
            case JUMP:
                vx = dir * SPEED * 0.9f;
                if (dir != 0) right = dir > 0;
                break;
            case PUNCH:
                vx = stateT < 0.10f ? face * 110f : 0f;
                if (stateT >= PUNCH_T) setState(IDLE);
                break;
            case KICK:
                vx = stateT < 0.14f ? face * 150f : 0f;
                if (stateT >= KICK_T) setState(IDLE);
                break;
            case SKILL:
                vx = 0f;
                if (!skillSpawned && stateT >= WAVE_SPAWN) {
                    skillSpawned = true;
                    Proj p = new Proj();
                    p.x = x;
                    p.y = 0f;
                    p.right = right;
                    p.vx = face * WAVE_SPEED;
                    projs.add(p);
                }
                if (stateT >= SKILL_T) setState(IDLE);
                break;
            case BLOCK:
                vx = 0f;
                if ((held & B_BLOCK) == 0) setState(IDLE);
                break;
            case HURT:
                vx *= Math.max(0f, 1f - 7f * dt);
                if (stateT >= HURT_T) {
                    if (hp <= 0f) { vx = right ? -80f : 80f; setState(KO); }
                    else setState(IDLE);
                }
                break;
            case KO:
            case WIN:
                vx *= Math.max(0f, 1f - 6f * dt);
                break;
            default:
                break;
        }
        // fisika
        x += vx * dt;
        if (x < minX) x = minX;
        if (x > maxX) x = maxX;
        if (y > 0f || vy > 0f) {
            vy -= GRAV * dt;
            y += vy * dt;
            if (y <= 0f) {
                y = 0f;
                vy = 0f;
                landT = 0f;
                if (state == JUMP) { vx = 0f; setState(IDLE); }
            }
        }
        for (int i = projs.size() - 1; i >= 0; i--) {
            Proj p = projs.get(i);
            p.x += p.vx * dt;
            p.t += dt;
            if (p.t > WAVE_LIFE || p.x < -300f || p.x > maxX + 600f) projs.remove(i);
        }
    }

    /** Kotak serang aktif {x1,y1,x2,y2} (y = tinggi dari tanah) atau null. */
    public float[] attackBox() {
        float f = right ? 1f : -1f;
        if (state == PUNCH && stateT >= 0.08f && stateT <= 0.22f) return box(f, 45f, 205f, 175f, 272f);
        if (state == KICK && stateT >= 0.14f && stateT <= 0.32f) return box(f, 45f, 270f, 140f, 245f);
        return null;
    }

    private float[] box(float f, float a, float b, float y1, float y2) {
        float xa = x + f * a, xb = x + f * b;
        return new float[]{Math.min(xa, xb), y1 + y, Math.max(xa, xb), y2 + y};
    }

    public float[] hurtBox() {
        if (state == KO) return new float[]{x - 175f, 0f, x + 175f, 92f};
        return new float[]{x - 58f, y, x + 58f, y + 335f};
    }
}
