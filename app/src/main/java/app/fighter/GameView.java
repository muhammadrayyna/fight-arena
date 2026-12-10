package app.fighter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Arena kosong untuk menguji satu karakter: gerak, lompat, pukul, tendang, skill, blok, serta tombol tes pose. */
public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    static final float VH = 720f;
    static final float DRAW = 0.80f;
    static final float GY = 610f;
    static final String[] POSES = {"idle", "walk1", "walk2", "punch", "kick", "skill", "block", "jump", "hurt", "ko", "win"};

    private final HashMap<String, Bitmap> bm = new HashMap<String, Bitmap>();
    private final HashMap<String, float[]> offs = new HashMap<String, float[]>();
    private Bitmap bg, wave, portrait;
    private volatile boolean loaded;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final ColorMatrixColorFilter flashCF;

    private Thread thread;
    private volatile boolean running;
    private int sw = 1, sh = 1;
    private float sc = 1f, viewW = 1600f, worldW = 2133f, camX;
    private Shader vignette;

    private Fighter f;
    private float time, shake;
    private boolean debug;

    // ---- animasi tambahan ----
    private static final int MW = 8, MH = 12;
    private final float[] mesh = new float[(MW + 1) * (MH + 1) * 2];
    private String curKey = "idle", prevKey = "idle";
    private float keyStart;
    private int prevState = -1, prevStepIdx = -1;
    private float prevY, prevStateT;
    private boolean koDust;
    private Shader glowShader;

    private static class Pt {
        float x, y, vx, vy, t, life, r;
        int type, col;
    }

    private final java.util.ArrayList<Pt> pts = new java.util.ArrayList<Pt>();

    // ---- input ----
    private volatile int held;
    private int prevHeld;
    private int latchBits;
    private final ConcurrentLinkedQueue<Integer> tests = new ConcurrentLinkedQueue<Integer>();
    // tombol bulat: cx, cy, r, bit
    private final float[][] btn = new float[8][4];
    private static final String[] TESTN = {"HURT", "KO", "WIN", "RESET", "DEBUG"};
    private final float[][] tbtn = new float[5][4];

    public GameView(Context ctx) {
        super(ctx);
        getHolder().addCallback(this);
        setFocusable(true);
        flashCF = new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                1, 0, 0, 0, 120, 0, 1, 0, 0, 120, 0, 0, 1, 0, 120, 0, 0, 0, 1, 0}));
        tp.setStrokeJoin(Paint.Join.ROUND);
    }

    // ===================== aset =====================
    private Bitmap decode(String file) {
        try {
            InputStream in = getContext().getAssets().open(file);
            try {
                return BitmapFactory.decodeStream(in);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void load() {
        bg = decode("bg_arena.jpg");
        if (bg != null) worldW = bg.getWidth() * (VH / bg.getHeight());
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(getContext().getAssets().open("chars/offsets.txt")));
            String ln;
            while ((ln = r.readLine()) != null) {
                String[] a = ln.trim().split(" ");
                if (a.length == 3) offs.put(a[0], new float[]{Float.parseFloat(a[1]), Float.parseFloat(a[2])});
            }
            r.close();
        } catch (Exception e) {
            // abaikan
        }
        for (String po : POSES) {
            Bitmap x = decode("chars/p1_" + po + ".png");
            if (x != null) bm.put(po, x);
        }
        wave = decode("chars/p1_wave.png");
        Bitmap pt = decode("chars/p1_portrait.png");
        if (pt != null) {
            int d = 128;
            portrait = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(portrait);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            cv.drawCircle(d / 2f, d / 2f, d / 2f, q);
            q.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            cv.drawBitmap(pt, null, new Rect(0, 0, d, d), q);
        }
        f = new Fighter(worldW / 2f);
        f.minX = 130f;
        f.maxX = worldW - 130f;
        camX = Math.max(0f, Math.min(worldW - viewW, f.x - viewW / 2f));
        loaded = true;
    }

    // ===================== surface =====================
    @Override
    public void surfaceCreated(SurfaceHolder h) {
        running = true;
        thread = new Thread(this, "game");
        thread.start();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int fmt, int w, int hh) {
        sw = w;
        sh = hh;
        sc = hh / VH;
        viewW = w / sc;
        vignette = new RadialGradient(sw / 2f, sh / 2f, Math.max(sw, sh) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0x66000000}, new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(0f, 0f, 1f, new int[]{0xDDDFF6FF, 0x889FE4FF, 0x009FE4FF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        layout();
    }

    private void layout() {
        float m = 20f;
        set(0, 140f + m, 610f, 66f, Fighter.B_LEFT);
        set(1, 310f + m, 610f, 66f, Fighter.B_RIGHT);
        set(2, 225f + m, 480f, 62f, Fighter.B_JUMP);
        set(3, viewW - 315f - m, 615f, 64f, Fighter.B_PUNCH);
        set(4, viewW - 165f - m, 525f, 64f, Fighter.B_KICK);
        set(5, viewW - 165f - m, 660f, 56f, Fighter.B_SKILL);
        set(6, viewW - 335f - m, 470f, 54f, Fighter.B_BLOCK);
        float w = 98f, g = 8f, x0 = viewW / 2f - (5 * w + 4 * g) / 2f;
        for (int i = 0; i < 5; i++) {
            tbtn[i][0] = x0 + i * (w + g);
            tbtn[i][1] = 664f;
            tbtn[i][2] = w;
            tbtn[i][3] = 44f;
        }
    }

    private void set(int i, float cx, float cy, float r, int bit) {
        btn[i][0] = cx;
        btn[i][1] = cy;
        btn[i][2] = r;
        btn[i][3] = bit;
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try {
            if (thread != null) thread.join(500);
        } catch (InterruptedException e) {
            // abaikan
        }
    }

    @Override
    public void run() {
        if (!loaded) {
            drawFrame();
            load();
        }
        long last = System.nanoTime();
        double acc = 0;
        while (running) {
            long now = System.nanoTime();
            acc += (now - last) / 1e9;
            last = now;
            if (acc > 0.1) acc = 0.1;
            while (acc >= 1.0 / 60.0) {
                try {
                    step(1f / 60f);
                } catch (Throwable e) {
                    // lewati frame bermasalah
                }
                acc -= 1.0 / 60.0;
            }
            drawFrame();
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void drawFrame() {
        Canvas c = null;
        try {
            c = Build.VERSION.SDK_INT >= 26 ? getHolder().lockHardwareCanvas() : getHolder().lockCanvas();
            if (c != null) render(c);
        } catch (Throwable e) {
            // abaikan
        } finally {
            if (c != null) {
                try {
                    getHolder().unlockCanvasAndPost(c);
                } catch (Throwable e) {
                    // abaikan
                }
            }
        }
    }

    // ===================== input =====================
    private int maskAt(float x, float y) {
        int m = 0;
        for (int i = 0; i < 7; i++) {
            float dx = x - btn[i][0], dy = y - btn[i][1], r = btn[i][2] + 14f;
            if (dx * dx + dy * dy <= r * r) m |= (int) btn[i][3];
        }
        return m;
    }

    private int testAt(float x, float y) {
        for (int i = 0; i < 5; i++) {
            if (x >= tbtn[i][0] && x <= tbtn[i][0] + tbtn[i][2] && y >= tbtn[i][1] && y <= tbtn[i][1] + tbtn[i][3]) return i;
        }
        return -1;
    }

    private synchronized void addLatch(int m) {
        latchBits |= m;
    }

    private synchronized int takeLatch() {
        int m = latchBits;
        latchBits = 0;
        return m;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        int h = 0;
        if (act != MotionEvent.ACTION_UP && act != MotionEvent.ACTION_CANCEL) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                if (act == MotionEvent.ACTION_POINTER_UP && i == idx) continue;
                h |= maskAt(e.getX(i) / sc, e.getY(i) / sc);
            }
        }
        held = h;
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            float x = e.getX(idx) / sc, y = e.getY(idx) / sc;
            addLatch(maskAt(x, y));
            int t = testAt(x, y);
            if (t >= 0) tests.add(t);
        }
        return true;
    }

    public boolean onBack() {
        return false;
    }

    // ===================== simulasi =====================
    private void step(float dt) {
        if (!loaded || f == null) return;
        time += dt;
        int h = held;
        int edge = (h & ~prevHeld) | takeLatch();
        prevHeld = h;
        Integer t;
        while ((t = tests.poll()) != null) {
            switch (t) {
                case 0: f.testHurt(); break;
                case 1: f.knockOut(); break;
                case 2: f.win(); break;
                case 3: f.reset(worldW / 2f); break;
                default: debug = !debug; break;
            }
        }
        f.update(dt, h, edge);
        events();
        updateParticles(dt);
        shake = Math.max(0f, shake - 60f * dt);
        float target = Math.max(0f, Math.min(worldW - viewW, f.x - viewW / 2f));
        camX += (target - camX) * Math.min(1f, 8f * dt);
    }

    // ===================== gambar =====================
    private void txt(Canvas c, String s, float x, float y, float size, int col, Paint.Align al, boolean bold) {
        tp.setTextSize(size);
        tp.setTextAlign(al);
        tp.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tp.setStyle(Paint.Style.STROKE);
        tp.setStrokeWidth(Math.max(2f, size * 0.16f));
        tp.setColor(0xDD000000);
        c.drawText(s, x, y, tp);
        tp.setStyle(Paint.Style.FILL);
        tp.setColor(col);
        c.drawText(s, x, y, tp);
    }

    private void render(Canvas c) {
        c.drawColor(0xFF000000);
        if (!loaded || f == null) {
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setStyle(Paint.Style.FILL);
            tp.setColor(0xFFFFFFFF);
            tp.setTextSize(40f);
            c.drawText("Loading...", sw / 2f, sh / 2f, tp);
            return;
        }
        c.save();
        c.scale(sc, sc);
        c.translate(-camX + (shake > 0f ? (float) Math.sin(time * 90f) * shake : 0f), shake > 0f ? (float) Math.cos(time * 77f) * shake * 0.6f : 0f);
        if (bg != null) {
            rf.set(0, 0, worldW, VH);
            c.drawBitmap(bg, null, rf, p);
        }
        drawFighter(c);
        drawParticles(c);
        drawWaves(c);
        if (debug) drawDebug(c);
        c.restore();
        if (vignette != null) {
            sp.setStyle(Paint.Style.FILL);
            sp.setShader(vignette);
            c.drawRect(0, 0, sw, sh, sp);
            sp.setShader(null);
        }
        c.save();
        c.scale(sc, sc);
        drawHud(c);
        drawControls(c);
        c.restore();
    }

    private String poseKey() {
        switch (f.state) {
            case Fighter.WALK: return ((int) (f.walkT / 0.17f)) % 2 == 0 ? "walk1" : "walk2";
            case Fighter.JUMP: return "jump";
            case Fighter.PUNCH: return "punch";
            case Fighter.KICK: return "kick";
            case Fighter.SKILL: return "skill";
            case Fighter.BLOCK: return "block";
            case Fighter.HURT: return "hurt";
            case Fighter.KO: return "ko";
            case Fighter.WIN: return "win";
            default: return "idle";
        }
    }

    private static float smooth(float t) {
        return t <= 0f ? 0f : (t >= 1f ? 1f : t * t * (3f - 2f * t));
    }

    /** Menggambar satu sprite dengan transformasi (squash, miring, ayun jubah lewat mesh). */
    private void sprite(Canvas c, String key, float px, float py, float sx, float sy, float rot, float alpha,
                        float sway, float lag, boolean flash, float dir) {
        Bitmap b = bm.get(key);
        float[] o = offs.get(key);
        if (b == null || o == null || alpha <= 0.01f) return;
        int bw = b.getWidth(), bh = b.getHeight();
        c.save();
        c.translate(px, py);
        c.scale(sx, sy);
        c.translate(0f, -150f);
        c.rotate(dir * rot);
        c.translate(0f, 150f);
        c.scale(dir * DRAW, DRAW);
        p.setAlpha(Math.max(0, Math.min(255, (int) (alpha * 255f))));
        if (flash) p.setColorFilter(flashCF);
        if (sway > 0.05f || Math.abs(lag) > 0.05f) {
            float ax = -o[0];
            int k = 0;
            for (int j = 0; j <= MH; j++) {
                float fy = j / (float) MH;
                float wy = smooth((fy - 0.28f) / 0.72f);
                for (int i = 0; i <= MW; i++) {
                    float fx = i / (float) MW;
                    float xb = bw * fx;
                    float wx = Math.max(0f, Math.min(1f, (ax - 45f - xb) / (ax * 0.75f)));
                    float w = wx * wy;
                    float dx = (sway * (float) Math.sin(time * 3.4f + fy * 3.4f + fx * 2.2f) + lag) * w;
                    float dy = 0.35f * sway * (float) Math.sin(time * 4.1f + fx * 4f) * w;
                    mesh[k++] = o[0] + xb + dx;
                    mesh[k++] = o[1] + bh * fy + dy;
                }
            }
            c.drawBitmapMesh(b, MW, MH, mesh, 0, null, 0, p);
        } else {
            c.drawBitmap(b, o[0], o[1], p);
        }
        p.setColorFilter(null);
        p.setAlpha(255);
        c.restore();
    }

    private void drawFighter(Canvas c) {
        float hh = Math.min(0.6f, f.y / 400f);
        float w = 92f * (1f - hh);
        sp.setStyle(Paint.Style.FILL);
        sp.setColor(0x77000000);
        rf.set(f.x - w, GY - 9f, f.x + w, GY + 9f);
        c.drawOval(rf, sp);

        float dir = f.right ? 1f : -1f;
        float t = f.stateT;
        String key = "idle";
        float sx = 1f, sy = 1f, rot = 0f, offx = 0f, offy = 0f, sway = 4f;
        boolean ghost = false;
        float glow = 0f;
        switch (f.state) {
            case Fighter.IDLE: {
                float bt = (float) Math.sin(time * 2.6f);
                sy = 1f + 0.014f * bt;
                sx = 1f - 0.006f * bt;
                break;
            }
            case Fighter.WALK: {
                int fr = ((int) (f.walkT / 0.12f)) % 4;
                key = fr == 0 ? "walk1" : (fr == 2 ? "walk2" : "idle");
                offy = Math.abs((float) Math.sin(f.walkT * 13f)) * 7f;
                rot = 3f;
                sway = 7f;
                break;
            }
            case Fighter.JUMP: {
                sway = 11f;
                if (t < 0.07f) {
                    sy = 0.90f;
                    sx = 1.10f;
                } else {
                    key = "jump";
                    if (f.vy > 0f) { sy = 1.05f; sx = 0.97f; rot = -2f; }
                    else rot = 4f;
                }
                break;
            }
            case Fighter.PUNCH: {
                sway = 8f;
                if (t < 0.07f) { rot = -5f; offx = -8f; sx = 0.98f; }
                else {
                    key = "punch";
                    float q = t < 0.24f ? 0f : (t - 0.24f) / (Fighter.PUNCH_T - 0.24f);
                    rot = 3f * (1f - q);
                    offx = 14f * (1f - q);
                    sx = 1f + 0.03f * (1f - q);
                    ghost = t < 0.22f;
                }
                break;
            }
            case Fighter.KICK: {
                sway = 8f;
                if (t < 0.10f) { rot = -6f; offx = -10f; sx = 0.98f; }
                else {
                    key = "kick";
                    float q = t < 0.34f ? 0f : (t - 0.34f) / (Fighter.KICK_T - 0.34f);
                    rot = -2f * (1f - q);
                    offx = 10f * (1f - q);
                    sx = 1f + 0.03f * (1f - q);
                    ghost = t < 0.34f;
                }
                break;
            }
            case Fighter.SKILL: {
                sway = 9f;
                glow = Math.min(1f, t / Fighter.WAVE_SPAWN);
                if (t < 0.12f) { key = "block"; sx = 0.98f; }
                else key = "skill";
                if (t >= Fighter.WAVE_SPAWN) {
                    float rc = (float) Math.exp(-(t - Fighter.WAVE_SPAWN) * 12f);
                    offx = -16f * rc;
                    glow = rc;
                }
                break;
            }
            case Fighter.BLOCK: {
                key = "block";
                sway = 3f;
                if (f.hitFlash > 0f) offx = -7f;
                break;
            }
            case Fighter.HURT: {
                float q = Math.min(1f, t / Fighter.HURT_T);
                key = "hurt";
                rot = -8f * (1f - q);
                sy = 1f - 0.07f * (1f - q);
                offx = (float) Math.sin(t * 70f) * 6f * (1f - q);
                sway = 10f;
                break;
            }
            case Fighter.KO: {
                if (t < 0.45f) {
                    float q = t / 0.45f;
                    key = "hurt";
                    rot = -8f - 30f * q;
                    offy = 70f * (float) Math.sin(Math.PI * q);
                    sway = 12f;
                } else {
                    key = "ko";
                    float u = t - 0.45f;
                    offy = 20f * (float) Math.exp(-u * 8f) * Math.abs((float) Math.cos(u * 22f));
                    sway = 0f;
                }
                break;
            }
            case Fighter.WIN: {
                key = "win";
                offy = Math.abs((float) Math.sin(t * 5f)) * 10f;
                sway = 6f;
                break;
            }
            default:
                break;
        }
        if (f.state != Fighter.JUMP && f.state != Fighter.KO && f.landT < 0.14f) {
            float q = 1f - f.landT / 0.14f;
            sy *= 1f - 0.10f * q;
            sx *= 1f + 0.06f * q;
        }
        if (!key.equals(curKey)) {
            prevKey = curKey;
            curKey = key;
            keyStart = time;
        }
        float fade = Math.min(1f, (time - keyStart) / 0.07f);
        float px = f.x + offx * dir, py = GY - f.y - offy;
        float lag = -(f.vx * dir) * 0.03f;
        boolean flash = f.hitFlash > 0f;
        if (ghost) {
            for (int k = 2; k >= 1; k--) sprite(c, key, px - dir * k * 30f, py, sx, sy, rot, 0.30f / k, sway, lag, false, dir);
        }
        if (fade < 1f) sprite(c, prevKey, px, py, sx, sy, rot, 1f, sway, lag, flash, dir);
        sprite(c, key, px, py, sx, sy, rot, fade < 1f ? fade : 1f, sway, lag, flash, dir);
        if (glow > 0.02f) {
            float r = 24f + 60f * glow;
            c.save();
            c.translate(f.x + dir * 176f, GY - f.y - 212f);
            c.scale(r, r);
            sp.setStyle(Paint.Style.FILL);
            sp.setShader(glowShader);
            c.drawCircle(0f, 0f, 1f, sp);
            sp.setShader(null);
            c.restore();
        }
    }

    // ---- kejadian + partikel ----
    private void burst(float x, float y, int n, float spread, int type, int col, float size) {
        for (int i = 0; i < n; i++) {
            Pt q = new Pt();
            float a = (float) (Math.random() * Math.PI);
            float sp0 = (0.4f + (float) Math.random()) * spread;
            q.x = x + (float) (Math.random() - 0.5) * 20f;
            q.y = y;
            q.vx = (float) Math.cos(a) * sp0 * (Math.random() < 0.5 ? -1f : 1f);
            q.vy = -(float) Math.sin(a) * sp0 * (type == 1 ? 1.2f : 0.35f);
            q.life = 0.35f + (float) Math.random() * 0.3f;
            q.r = size * (0.6f + (float) Math.random() * 0.8f);
            q.type = type;
            q.col = col;
            pts.add(q);
        }
    }

    private void events() {
        float dir = f.right ? 1f : -1f;
        if (f.state != prevState) {
            if (f.state == Fighter.HURT) {
                burst(f.x + dir * 30f, GY - f.y - 200f, 10, 380f, 1, 0xFFFFE7A0, 7f);
                shake = 7f;
            }
            if (f.state == Fighter.JUMP) burst(f.x, GY, 8, 220f, 0, 0xFFB8BED8, 14f);
            if (f.state == Fighter.KO) koDust = false;
            prevState = f.state;
        }
        if (prevY > 0f && f.y <= 0f && f.state != Fighter.KO) burst(f.x, GY, 12, 300f, 0, 0xFFB8BED8, 16f);
        prevY = f.y;
        if (f.state == Fighter.WALK) {
            int idx = ((int) (f.walkT / 0.12f));
            if (idx != prevStepIdx && (idx % 2) == 1) burst(f.x - dir * 14f, GY, 2, 120f, 0, 0xFFA8AEC8, 9f);
            prevStepIdx = idx;
        } else {
            prevStepIdx = -1;
        }
        if (f.state == Fighter.SKILL && prevStateT < Fighter.WAVE_SPAWN && f.stateT >= Fighter.WAVE_SPAWN) {
            burst(f.x + dir * 176f, GY - f.y - 212f, 14, 520f, 1, 0xFF9FE4FF, 6f);
            shake = 6f;
        }
        if (f.state == Fighter.KO && !koDust && f.stateT >= 0.45f) {
            koDust = true;
            burst(f.x, GY, 16, 380f, 0, 0xFFB8BED8, 20f);
            shake = 9f;
        }
        prevStateT = f.state == prevState ? f.stateT : 0f;
    }

    private void updateParticles(float dt) {
        for (int i = pts.size() - 1; i >= 0; i--) {
            Pt q = pts.get(i);
            q.t += dt;
            q.x += q.vx * dt;
            q.y += q.vy * dt;
            q.vx *= Math.max(0f, 1f - 3.5f * dt);
            q.vy *= Math.max(0f, 1f - 3.5f * dt);
            if (q.type == 1) q.vy += 500f * dt;
            if (q.t >= q.life) pts.remove(i);
        }
    }

    private void drawParticles(Canvas c) {
        sp.setStyle(Paint.Style.FILL);
        for (Pt q : pts) {
            float k = q.t / q.life;
            int a = (int) ((1f - k) * (q.type == 1 ? 255f : 150f));
            sp.setColor((a << 24) | (q.col & 0xFFFFFF));
            c.drawCircle(q.x, q.y, q.type == 1 ? q.r * (1f - k * 0.6f) : q.r * (0.6f + k * 1.4f), sp);
        }
    }

    private void drawWaves(Canvas c) {
        if (wave == null) return;
        float[] o = offs.get("wave");
        if (o == null) return;
        for (Fighter.Proj pr : f.projs) {
            float dir = pr.right ? 1f : -1f;
            float a = Math.min(1f, pr.t / 0.08f) * Math.min(1f, (Fighter.WAVE_LIFE - pr.t) / 0.3f);
            float s = DRAW * (0.7f + 0.3f * Math.min(1f, pr.t / 0.15f));
            for (int k = 3; k >= 0; k--) {
                float al = k == 0 ? a : a * 0.30f / k;
                c.save();
                c.translate(pr.x - dir * k * 46f, GY - pr.y);
                c.scale(dir * s, s);
                p.setAlpha(Math.max(0, Math.min(255, (int) (al * 255f))));
                c.drawBitmap(wave, o[0], o[1], p);
                p.setAlpha(255);
                c.restore();
            }
        }
    }

    private void box(Canvas c, float[] b, int col) {
        if (b == null) return;
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(3f);
        sp.setColor(col);
        c.drawRect(b[0], GY - b[3], b[2], GY - b[1], sp);
    }

    private void drawDebug(Canvas c) {
        box(c, f.hurtBox(), 0xFF4CFF6A);
        box(c, f.attackBox(), 0xFFFF4C4C);
        sp.setStyle(Paint.Style.STROKE);
        sp.setColor(0xFFFFFF00);
        sp.setStrokeWidth(3f);
        c.drawLine(f.x - 14f, GY - f.y, f.x + 14f, GY - f.y, sp);
        c.drawLine(f.x, GY - f.y - 14f, f.x, GY - f.y + 14f, sp);
    }

    private void drawHud(Canvas c) {
        float m = 36f;
        // potret + HP pemain
        if (portrait != null) {
            rf.set(m, 22f, m + 96f, 118f);
            c.drawBitmap(portrait, null, rf, p);
        }
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(4f);
        sp.setColor(0xFFC8A24A);
        c.drawCircle(m + 48f, 70f, 49f, sp);
        float bx = m + 112f, bw = Math.min(520f, viewW * 0.30f);
        txt(c, "KAEL", bx, 50f, 28f, 0xFFFFFFFF, Paint.Align.LEFT, true);
        bar(c, bx, 60f, bw, 24f, f.hp / f.maxHp, 0xFF4CD964, 0xFFB8F06A);
        txt(c, (int) Math.ceil(f.hp) + " / " + (int) f.maxHp, bx + bw, 52f, 20f, 0xFFD8E0F0, Paint.Align.RIGHT, false);
        float cd = f.skillCd > 0 ? 1f - f.skillCd / Fighter.SKILL_CD : 1f;
        bar(c, bx, 94f, bw * 0.55f, 12f, cd, 0xFF3FB8FF, 0xFF9FE4FF);
        txt(c, "SKILL", bx + bw * 0.55f + 10f, 106f, 18f, cd >= 1f ? 0xFF9FE4FF : 0xFF8090A8, Paint.Align.LEFT, true);

        // slot lawan (kosong)
        float ox = viewW - m - bw;
        txt(c, "NO OPPONENT", viewW - m, 50f, 24f, 0xFF8090A8, Paint.Align.RIGHT, true);
        sp.setStyle(Paint.Style.FILL);
        sp.setColor(0x66000000);
        rf.set(ox, 60f, ox + bw, 84f);
        c.drawRoundRect(rf, 8f, 8f, sp);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(2f);
        sp.setColor(0x558090A8);
        c.drawRoundRect(rf, 8f, 8f, sp);

        txt(c, "TRAINING ARENA", viewW / 2f, 44f, 26f, 0xFFE8D8A0, Paint.Align.CENTER, true);
        if (debug) txt(c, "STATE: " + Fighter.NAMES[f.state] + "   x=" + (int) f.x + " y=" + (int) f.y, viewW / 2f, 76f, 22f, 0xFFFFFF88, Paint.Align.CENTER, false);

        if (f.state == Fighter.KO) {
            float a = Math.min(1f, f.stateT / 0.4f);
            txt(c, "K.O.", viewW / 2f, 300f, 150f, ((int) (a * 255f) << 24) | 0xFF5A4A, Paint.Align.CENTER, true);
        } else if (f.state == Fighter.WIN) {
            float a = Math.min(1f, f.stateT / 0.4f);
            txt(c, "VICTORY", viewW / 2f, 300f, 120f, ((int) (a * 255f) << 24) | 0xFFD34A, Paint.Align.CENTER, true);
        }
    }

    private void bar(Canvas c, float x, float y, float w, float h, float v, int c1, int c2) {
        v = Math.max(0f, Math.min(1f, v));
        sp.setStyle(Paint.Style.FILL);
        sp.setColor(0xCC000000);
        rf.set(x - 3f, y - 3f, x + w + 3f, y + h + 3f);
        c.drawRoundRect(rf, h / 2f + 3f, h / 2f + 3f, sp);
        if (v > 0f) {
            sp.setShader(new LinearGradient(0, y, 0, y + h, c2, c1, Shader.TileMode.CLAMP));
            rf.set(x, y, x + w * v, y + h);
            c.drawRoundRect(rf, h / 2f, h / 2f, sp);
            sp.setShader(null);
        }
    }

    private void drawControls(Canvas c) {
        int h = held;
        String[] lab = {null, null, null, "PUNCH", "KICK", "SKILL", "BLOCK"};
        for (int i = 0; i < 7; i++) {
            float cx = btn[i][0], cy = btn[i][1], r = btn[i][2];
            boolean on = (h & (int) btn[i][3]) != 0;
            boolean dim = i == 5 && f.skillCd > 0f;
            sp.setStyle(Paint.Style.FILL);
            sp.setColor(on ? 0xAA5A7AB8 : 0x77101826);
            c.drawCircle(cx, cy, r, sp);
            sp.setStyle(Paint.Style.STROKE);
            sp.setStrokeWidth(3f);
            sp.setColor(on ? 0xFFFFE08A : (dim ? 0x88806040 : 0xCCC8A24A));
            c.drawCircle(cx, cy, r, sp);
            sp.setStyle(Paint.Style.FILL);
            sp.setColor(on ? 0xFFFFFFFF : 0xDDE8EEFF);
            if (i == 0) tri(c, cx, cy, -1f, 0f, 24f);
            else if (i == 1) tri(c, cx, cy, 1f, 0f, 24f);
            else if (i == 2) tri(c, cx, cy, 0f, -1f, 24f);
            else txt(c, lab[i], cx, cy + 8f, i == 3 || i == 4 ? 24f : 21f, dim ? 0xFF8090A8 : 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
        // tombol tes
        for (int i = 0; i < 5; i++) {
            float[] t = tbtn[i];
            boolean on = i == 4 && debug;
            sp.setStyle(Paint.Style.FILL);
            sp.setColor(on ? 0xCC3A5A3A : 0xAA101826);
            rf.set(t[0], t[1], t[0] + t[2], t[1] + t[3]);
            c.drawRoundRect(rf, 10f, 10f, sp);
            sp.setStyle(Paint.Style.STROKE);
            sp.setStrokeWidth(2f);
            sp.setColor(on ? 0xFF8CFF9A : 0xAA8090A8);
            c.drawRoundRect(rf, 10f, 10f, sp);
            txt(c, TESTN[i], t[0] + t[2] / 2f, t[1] + 30f, 21f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
        txt(c, "TEST POSE", viewW / 2f, 655f, 16f, 0xFF8090A8, Paint.Align.CENTER, true);
    }

    private void tri(Canvas c, float cx, float cy, float dx, float dy, float s) {
        // segitiga menghadap (dx, dy)
        float px = -dy, py = dx;
        path.reset();
        path.moveTo(cx + dx * s, cy + dy * s);
        path.lineTo(cx - dx * s * 0.6f + px * s, cy - dy * s * 0.6f + py * s);
        path.lineTo(cx - dx * s * 0.6f - px * s, cy - dy * s * 0.6f - py * s);
        path.close();
        c.drawPath(path, sp);
    }
}
