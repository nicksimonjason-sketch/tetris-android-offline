package br.com.salomao.tetrisneon;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tetris Neon — Tetris clássico, 100% offline, sem nenhuma dependência externa.
 *
 * Tudo (tabuleiro, peças, painéis e botões) é desenhado em Canvas numa única
 * View, o que mantém o APK leve e o jogo rápido em qualquer celular.
 */
public class MainActivity extends Activity {

    private TetrisView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        gameView = new TetrisView(this);
        setContentView(gameView);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameView != null) gameView.autoPause();
    }

    // ------------------------------------------------------------------ View

    static class TetrisView extends View {

        // ----- Constantes do jogo
        private static final int COLS = 10;
        private static final int ROWS = 20;
        private static final int LOCK_DELAY_MS = 500;
        private static final int MAX_LOCK_RESETS = 15;
        private static final int CLEAR_ANIM_MS = 190;

        // ----- Paleta "Neon sobre azul-noite"
        private static final int BG_TOP = 0xFF0B1026;
        private static final int BG_BOTTOM = 0xFF1D1145;
        private static final int PANEL = 0xE6141B3D;
        private static final int PANEL_BORDER = 0xFF33407A;
        private static final int GRID_LINE = 0x14FFFFFF;
        private static final int TEXT = 0xFFE8ECFF;
        private static final int TEXT_DIM = 0xFF9AA7D9;
        private static final int ACCENT_PINK = 0xFFFF4D8D;
        private static final int ACCENT_CYAN = 0xFF22D3EE;

        /** Cores das 7 peças: I, O, T, S, Z, J, L. */
        private static final int[] PIECE_COLORS = {
                0xFF22D3EE, // I ciano
                0xFFFACC15, // O amarelo
                0xFFA855F7, // T roxo
                0xFF4ADE80, // S verde
                0xFFFB7185, // Z rosa/vermelho
                0xFF60A5FA, // J azul
                0xFFFB923C  // L laranja
        };

        /** Formas no padrão SRS: SHAPES[peça][rotação][bloco] = {x, y}. */
        private static final int[][][][] SHAPES = {
                // I
                {{{0,1},{1,1},{2,1},{3,1}}, {{2,0},{2,1},{2,2},{2,3}},
                 {{0,2},{1,2},{2,2},{3,2}}, {{1,0},{1,1},{1,2},{1,3}}},
                // O
                {{{0,0},{1,0},{0,1},{1,1}}, {{0,0},{1,0},{0,1},{1,1}},
                 {{0,0},{1,0},{0,1},{1,1}}, {{0,0},{1,0},{0,1},{1,1}}},
                // T
                {{{1,0},{0,1},{1,1},{2,1}}, {{1,0},{1,1},{2,1},{1,2}},
                 {{0,1},{1,1},{2,1},{1,2}}, {{1,0},{0,1},{1,1},{1,2}}},
                // S
                {{{1,0},{2,0},{0,1},{1,1}}, {{1,0},{1,1},{2,1},{2,2}},
                 {{1,1},{2,1},{0,2},{1,2}}, {{0,0},{0,1},{1,1},{1,2}}},
                // Z
                {{{0,0},{1,0},{1,1},{2,1}}, {{2,0},{1,1},{2,1},{1,2}},
                 {{0,1},{1,1},{1,2},{2,2}}, {{1,0},{0,1},{1,1},{0,2}}},
                // J
                {{{0,0},{0,1},{1,1},{2,1}}, {{1,0},{2,0},{1,1},{1,2}},
                 {{0,1},{1,1},{2,1},{2,2}}, {{1,0},{1,1},{0,2},{1,2}}},
                // L
                {{{2,0},{0,1},{1,1},{2,1}}, {{1,0},{1,1},{1,2},{2,2}},
                 {{0,1},{1,1},{2,1},{0,2}}, {{0,0},{1,0},{1,1},{1,2}}}
        };

        private enum State { READY, PLAYING, PAUSED, GAME_OVER }

        // ----- Estado
        private final int[][] board = new int[ROWS][COLS]; // 0 = vazio, senão peça+1
        private State state = State.READY;
        private final ArrayDeque<Integer> queue = new ArrayDeque<>();
        private int current = -1, rotation = 0, px = 3, py = 0;
        private int holdPiece = -1;
        private boolean canHold = true;
        private int score = 0, best = 0, lines = 0, level = 1;
        private long lastFallAt = 0, groundedSince = 0;
        private int lockResets = 0;
        private boolean softDropping = false;
        private final List<Integer> clearingRows = new ArrayList<>();
        private long clearStartedAt = 0;
        private String flashText = null;
        private long flashUntil = 0;
        private boolean muted = false;

        private final SharedPreferences prefs;
        private ToneGenerator tones;
        private final Handler handler = new Handler(Looper.getMainLooper());

        // ----- Layout (recalculado em onSizeChanged)
        private float cell, boardX, boardY, panelX, panelW;
        private final RectF soundBtn = new RectF();
        private final RectF pauseBtn = new RectF();
        private final RectF overlayBtn = new RectF();
        private final List<Btn> buttons = new ArrayList<>();

        private static class Btn {
            final int id; final String glyph; final String caption;
            final RectF rect = new RectF(); boolean pressed;
            Btn(int id, String glyph, String caption) {
                this.id = id; this.glyph = glyph; this.caption = caption;
            }
        }
        private static final int B_LEFT = 1, B_RIGHT = 2, B_DOWN = 3, B_ROTATE = 4,
                B_DROP = 5, B_HOLD = 6, B_PAUSE = 7, B_NEW = 8;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TetrisView(Context context) {
            super(context);
            setFocusable(true);
            prefs = context.getSharedPreferences("tetris_neon", Context.MODE_PRIVATE);
            best = prefs.getInt("best", 0);
            muted = prefs.getBoolean("muted", false);
            try { tones = new ToneGenerator(AudioManager.STREAM_MUSIC, 55); }
            catch (Exception ignored) { tones = null; }
            refillQueue();
            handler.post(tick);
        }

        // ---------------------------------------------------------- ciclo

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                step();
                invalidate();
                handler.postDelayed(this, 33);
            }
        };

        private void step() {
            if (state != State.PLAYING) return;
            long now = System.currentTimeMillis();

            if (!clearingRows.isEmpty()) {
                if (now - clearStartedAt >= CLEAR_ANIM_MS) finishClear();
                return;
            }
            if (current < 0) return;

            if (collides(current, rotation, px, py + 1)) {
                if (groundedSince == 0) groundedSince = now;
                if (now - groundedSince >= LOCK_DELAY_MS) lockPiece();
            } else {
                groundedSince = 0;
                long interval = softDropping ? 40 : gravityMs();
                if (now - lastFallAt >= interval) {
                    py++;
                    if (softDropping) score += 1;
                    lastFallAt = now;
                }
            }
        }

        private long gravityMs() {
            return Math.max(60L, (long) (800 * Math.pow(0.85, level - 1)));
        }

        void autoPause() {
            if (state == State.PLAYING) { state = State.PAUSED; invalidate(); }
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            handler.removeCallbacksAndMessages(null);
            if (tones != null) { tones.release(); tones = null; }
        }

        // ---------------------------------------------------------- regras

        private void refillQueue() {
            while (queue.size() < 14) {
                List<Integer> bag = new ArrayList<>();
                for (int i = 0; i < 7; i++) bag.add(i);
                Collections.shuffle(bag);
                queue.addAll(bag);
            }
        }

        private void newGame() {
            for (int r = 0; r < ROWS; r++)
                for (int c = 0; c < COLS; c++) board[r][c] = 0;
            score = 0; lines = 0; level = 1;
            holdPiece = -1; canHold = true;
            clearingRows.clear();
            queue.clear(); refillQueue();
            state = State.PLAYING;
            spawn(queue.poll());
            flash("BOA SORTE!", 900);
        }

        private void spawn(int type) {
            current = type;
            rotation = 0;
            px = (type == 1) ? 4 : 3;
            py = -1;
            lockResets = 0;
            groundedSince = 0;
            lastFallAt = System.currentTimeMillis();
            refillQueue();
            if (collides(current, rotation, px, py)) {
                gameOver();
            }
        }

        private boolean collides(int type, int rot, int ox, int oy) {
            for (int[] b : SHAPES[type][rot]) {
                int x = ox + b[0], y = oy + b[1];
                if (x < 0 || x >= COLS || y >= ROWS) return true;
                if (y >= 0 && board[y][x] != 0) return true;
            }
            return false;
        }

        private void move(int dx) {
            if (!canAct()) return;
            if (!collides(current, rotation, px + dx, py)) {
                px += dx;
                resetLockDelay();
            }
        }

        private void rotate() {
            if (!canAct()) return;
            int next = (rotation + 1) % 4;
            int[][] kicks = {{0,0},{-1,0},{1,0},{-2,0},{2,0},{0,-1},{-1,-1},{1,-1}};
            for (int[] k : kicks) {
                if (!collides(current, next, px + k[0], py + k[1])) {
                    rotation = next; px += k[0]; py += k[1];
                    resetLockDelay();
                    beep(880, 35);
                    return;
                }
            }
        }

        private void softStep() {
            if (!canAct()) return;
            if (!collides(current, rotation, px, py + 1)) {
                py++; score += 1; lastFallAt = System.currentTimeMillis();
            }
        }

        private void hardDrop() {
            if (!canAct()) return;
            int dist = 0;
            while (!collides(current, rotation, px, py + 1)) { py++; dist++; }
            score += dist * 2;
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            lockPiece();
        }

        private void hold() {
            if (!canAct() || !canHold) return;
            canHold = false;
            int old = current;
            if (holdPiece < 0) {
                holdPiece = old;
                spawn(queue.poll());
            } else {
                int swap = holdPiece;
                holdPiece = old;
                spawn(swap);
            }
            beep(660, 40);
        }

        private boolean canAct() {
            return state == State.PLAYING && current >= 0 && clearingRows.isEmpty();
        }

        private void resetLockDelay() {
            if (groundedSince != 0 && lockResets < MAX_LOCK_RESETS) {
                groundedSince = System.currentTimeMillis();
                lockResets++;
            }
        }

        private void lockPiece() {
            for (int[] b : SHAPES[current][rotation]) {
                int x = px + b[0], y = py + b[1];
                if (y < 0) { gameOver(); return; }
                board[y][x] = current + 1;
            }
            current = -1;
            canHold = true;
            beep(220, 45);

            clearingRows.clear();
            for (int r = 0; r < ROWS; r++) {
                boolean full = true;
                for (int c = 0; c < COLS; c++) if (board[r][c] == 0) { full = false; break; }
                if (full) clearingRows.add(r);
            }
            if (!clearingRows.isEmpty()) {
                clearStartedAt = System.currentTimeMillis();
            } else {
                spawn(queue.poll());
            }
        }

        private void finishClear() {
            int n = clearingRows.size();
            int[] points = {0, 100, 300, 500, 800};
            int gained = points[n] * level;
            score += gained;
            lines += n;
            int newLevel = lines / 10 + 1;
            if (n == 4) flash("TETRIS!  +" + gained, 1300);
            else if (newLevel > level) flash("NÍVEL " + newLevel + "!", 1100);
            else flash("+" + gained, 700);
            level = newLevel;
            beep(n == 4 ? 1320 : 990, n == 4 ? 220 : 110);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

            List<int[]> kept = new ArrayList<>();
            for (int r = 0; r < ROWS; r++)
                if (!clearingRows.contains(r)) kept.add(board[r].clone());
            while (kept.size() < ROWS) kept.add(0, new int[COLS]);
            for (int r = 0; r < ROWS; r++) board[r] = kept.get(r);

            clearingRows.clear();
            spawn(queue.poll());
        }

        private void gameOver() {
            state = State.GAME_OVER;
            if (score > best) {
                best = score;
                prefs.edit().putInt("best", best).apply();
            }
            beep(196, 350);
        }

        private int ghostY() {
            int gy = py;
            while (!collides(current, rotation, px, gy + 1)) gy++;
            return gy;
        }

        private void flash(String text, long ms) {
            flashText = text;
            flashUntil = System.currentTimeMillis() + ms;
        }

        private void beep(int freq, int ms) {
            if (muted || tones == null) return;
            try {
                // ToneGenerator trabalha com tons DTMF; mapeamos a frequência
                // para o tom mais próximo só para dar feedback sonoro leve.
                int tone = freq >= 1200 ? ToneGenerator.TONE_DTMF_9
                        : freq >= 800 ? ToneGenerator.TONE_DTMF_5
                        : freq >= 500 ? ToneGenerator.TONE_DTMF_2
                        : ToneGenerator.TONE_DTMF_0;
                tones.startTone(tone, ms);
            } catch (Exception ignored) { }
        }

        // ---------------------------------------------------------- layout

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float margin = w * 0.04f;
            float headerH = h * 0.085f;
            float controlsH = h * 0.185f;
            float gap = w * 0.03f;
            float panelTarget = w * 0.27f;
            float availH = h - headerH - controlsH - margin * 1.4f;
            float availBoardW = w - margin * 2 - gap - panelTarget;
            cell = Math.min(availH / ROWS, availBoardW / COLS);
            float boardW = cell * COLS, boardH = cell * ROWS;
            panelW = w - margin * 2 - gap - boardW;
            boardX = margin;
            boardY = headerH + (availH - boardH) / 2f;
            panelX = boardX + boardW + gap;

            float icon = headerH * 0.62f;
            float iconY = (headerH - icon) / 2f + h * 0.008f;
            pauseBtn.set(w - margin - icon, iconY, w - margin, iconY + icon);
            soundBtn.set(pauseBtn.left - gap - icon, iconY, pauseBtn.left - gap, iconY + icon);

            buttons.clear();
            float ctrlY = h - controlsH;
            float row1H = controlsH * 0.58f;
            float row2H = controlsH * 0.34f;
            float btnGap = w * 0.018f;
            String[][] row1 = {
                    {"◀", "ESQUERDA"}, {"▶", "DIREITA"}, {"▼", "DESCER"},
                    {"↻", "GIRAR"}, {"⇓", "SOLTAR"}};
            int[] row1Ids = {B_LEFT, B_RIGHT, B_DOWN, B_ROTATE, B_DROP};
            float bw = (w - margin * 2 - btnGap * 4) / 5f;
            for (int i = 0; i < 5; i++) {
                Btn b = new Btn(row1Ids[i], row1[i][0], row1[i][1]);
                float x = margin + i * (bw + btnGap);
                b.rect.set(x, ctrlY, x + bw, ctrlY + row1H);
                buttons.add(b);
            }
            String[][] row2 = {{"⇄  GUARDAR", ""}, {"❚❚  PAUSAR", ""}, {"↺  NOVO JOGO", ""}};
            int[] row2Ids = {B_HOLD, B_PAUSE, B_NEW};
            float bw2 = (w - margin * 2 - btnGap * 2) / 3f;
            float y2 = ctrlY + row1H + controlsH * 0.06f;
            for (int i = 0; i < 3; i++) {
                Btn b = new Btn(row2Ids[i], row2[i][0], row2[i][1]);
                float x = margin + i * (bw2 + btnGap);
                b.rect.set(x, y2, x + bw2, y2 + row2H);
                buttons.add(b);
            }
        }

        // ---------------------------------------------------------- desenho

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();

            paint.setShader(new LinearGradient(0, 0, w * 0.4f, h,
                    BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            drawBackdrop(canvas, w, h);
            drawHeader(canvas, w, h);
            drawBoard(canvas);
            drawPanel(canvas);
            drawButtons(canvas);
            drawFlash(canvas);
            if (state != State.PLAYING) drawOverlay(canvas, w, h);
        }

        /** Quadradinhos translúcidos decorativos ao fundo. */
        private void drawBackdrop(Canvas canvas, int w, int h) {
            float s = w * 0.055f;
            float[][] spots = {{0.06f, 0.16f}, {0.88f, 0.30f}, {0.80f, 0.62f},
                    {0.04f, 0.70f}, {0.93f, 0.08f}, {0.14f, 0.88f}};
            for (int i = 0; i < spots.length; i++) {
                paint.setColor(PIECE_COLORS[i % PIECE_COLORS.length]);
                paint.setAlpha(26);
                float x = spots[i][0] * w, y = spots[i][1] * h;
                canvas.drawRoundRect(x, y, x + s, y + s, s * 0.25f, s * 0.25f, paint);
            }
            paint.setAlpha(255);
        }

        private void drawHeader(Canvas canvas, int w, int h) {
            float margin = w * 0.04f;
            float baseY = h * 0.058f;
            textPaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTextSize(h * 0.042f);
            textPaint.setLetterSpacing(0.06f);
            textPaint.setShader(new LinearGradient(margin, 0, margin + w * 0.45f, 0,
                    ACCENT_CYAN, ACCENT_PINK, Shader.TileMode.CLAMP));
            canvas.drawText("TETRIS", margin, baseY, textPaint);
            float titleW = textPaint.measureText("TETRIS ");
            textPaint.setShader(null);
            textPaint.setColor(TEXT);
            canvas.drawText("NEON", margin + titleW, baseY, textPaint);
            textPaint.setLetterSpacing(0f);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            textPaint.setTextSize(h * 0.016f);
            textPaint.setColor(TEXT_DIM);
            canvas.drawText("clássico • 100% offline", margin + 2, baseY + h * 0.024f, textPaint);

            drawIconButton(canvas, soundBtn, "♪");
            if (muted) { // risca o ícone de som
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.5f);
                paint.setColor(ACCENT_PINK);
                canvas.drawLine(soundBtn.left + soundBtn.width() * 0.22f,
                        soundBtn.bottom - soundBtn.height() * 0.22f,
                        soundBtn.right - soundBtn.width() * 0.22f,
                        soundBtn.top + soundBtn.height() * 0.22f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawIconButton(canvas, pauseBtn, state == State.PLAYING ? "❚❚" : "▶");
        }

        private void drawIconButton(Canvas canvas, RectF r, String glyph) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(PANEL);
            canvas.drawRoundRect(r, r.width() * 0.32f, r.width() * 0.32f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(PANEL_BORDER);
            canvas.drawRoundRect(r, r.width() * 0.32f, r.width() * 0.32f, paint);
            paint.setStyle(Paint.Style.FILL);
            textPaint.setColor(TEXT);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            textPaint.setTextSize(r.height() * 0.42f);
            canvas.drawText(glyph, r.centerX(),
                    r.centerY() + r.height() * 0.15f, textPaint);
        }

        private void drawBoard(Canvas canvas) {
            float bw = cell * COLS, bh = cell * ROWS;
            RectF frame = new RectF(boardX - 6, boardY - 6, boardX + bw + 6, boardY + bh + 6);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(PANEL);
            canvas.drawRoundRect(frame, cell * 0.45f, cell * 0.45f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setShader(new LinearGradient(frame.left, frame.top, frame.right, frame.bottom,
                    ACCENT_CYAN, ACCENT_PINK, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(frame, cell * 0.45f, cell * 0.45f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);

            // grade
            paint.setColor(GRID_LINE);
            for (int c = 1; c < COLS; c++)
                canvas.drawRect(boardX + c * cell - 0.5f, boardY,
                        boardX + c * cell + 0.5f, boardY + bh, paint);
            for (int r = 1; r < ROWS; r++)
                canvas.drawRect(boardX, boardY + r * cell - 0.5f,
                        boardX + bw, boardY + r * cell + 0.5f, paint);

            // blocos fixos
            long now = System.currentTimeMillis();
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (board[r][c] == 0) continue;
                    drawBlock(canvas, boardX + c * cell, boardY + r * cell, cell,
                            PIECE_COLORS[board[r][c] - 1], 255, false);
                    if (clearingRows.contains(r)) {
                        float pulse = 0.45f + 0.4f * (float) Math.sin(now / 28.0);
                        paint.setColor(Color.WHITE);
                        paint.setAlpha((int) (255 * Math.max(0f, Math.min(1f, pulse))));
                        float pad = cell * 0.05f;
                        canvas.drawRoundRect(boardX + c * cell + pad, boardY + r * cell + pad,
                                boardX + (c + 1) * cell - pad, boardY + (r + 1) * cell - pad,
                                cell * 0.22f, cell * 0.22f, paint);
                        paint.setAlpha(255);
                    }
                }
            }

            // peça atual + fantasma
            if (current >= 0 && (state == State.PLAYING || state == State.PAUSED)) {
                int gy = ghostY();
                if (gy != py) {
                    for (int[] b : SHAPES[current][rotation]) {
                        int y = gy + b[1];
                        if (y < 0) continue;
                        drawBlock(canvas, boardX + (px + b[0]) * cell, boardY + y * cell,
                                cell, PIECE_COLORS[current], 70, true);
                    }
                }
                for (int[] b : SHAPES[current][rotation]) {
                    int y = py + b[1];
                    if (y < 0) continue;
                    drawBlock(canvas, boardX + (px + b[0]) * cell, boardY + y * cell,
                            cell, PIECE_COLORS[current], 255, false);
                }
            }
        }

        /** Bloco arredondado com degradê, brilho no topo e contorno suave. */
        private void drawBlock(Canvas canvas, float x, float y, float size,
                               int color, int alpha, boolean ghost) {
            float pad = size * 0.055f;
            RectF r = new RectF(x + pad, y + pad, x + size - pad, y + size - pad);
            float radius = size * 0.24f;
            if (ghost) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2f, size * 0.07f));
                paint.setColor(color);
                paint.setAlpha(150);
                canvas.drawRoundRect(r, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(255);
                return;
            }
            int light = blend(color, Color.WHITE, 0.45f);
            int dark = blend(color, Color.BLACK, 0.28f);
            paint.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom,
                    light, color, Shader.TileMode.CLAMP));
            paint.setAlpha(alpha);
            canvas.drawRoundRect(r, radius, radius, paint);
            paint.setShader(null);
            // brilho
            paint.setColor(Color.WHITE);
            paint.setAlpha((int) (alpha * 0.35f));
            canvas.drawRoundRect(r.left + size * 0.12f, r.top + size * 0.08f,
                    r.right - size * 0.12f, r.top + size * 0.34f,
                    size * 0.16f, size * 0.16f, paint);
            // contorno
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, size * 0.05f));
            paint.setColor(dark);
            paint.setAlpha(alpha);
            canvas.drawRoundRect(r, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
        }

        private int blend(int a, int b, float t) {
            int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
            int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
            int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
            return Color.rgb(r, g, bl);
        }

        private void drawPanel(Canvas canvas) {
            float y = boardY;
            float boxH = cell * 4.4f;
            y = drawPieceBox(canvas, y, boxH, "PRÓXIMA",
                    queue.isEmpty() ? -1 : queue.peek(), true);
            y = drawPieceBox(canvas, y, boxH, "GUARDADA", holdPiece, canHold);
            y = drawStat(canvas, y, "PONTOS", String.valueOf(score), ACCENT_CYAN);
            y = drawStat(canvas, y, "RECORDE", String.valueOf(Math.max(best, score)), ACCENT_PINK);
            y = drawStat(canvas, y, "NÍVEL", String.valueOf(level), TEXT);
            drawStat(canvas, y, "LINHAS", String.valueOf(lines), TEXT);
        }

        private float drawPieceBox(Canvas canvas, float y, float boxH,
                                   String label, int type, boolean enabled) {
            RectF box = new RectF(panelX, y, panelX + panelW, y + boxH);
            paint.setColor(PANEL);
            canvas.drawRoundRect(box, cell * 0.4f, cell * 0.4f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(PANEL_BORDER);
            canvas.drawRoundRect(box, cell * 0.4f, cell * 0.4f, paint);
            paint.setStyle(Paint.Style.FILL);

            textPaint.setColor(TEXT_DIM);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            textPaint.setLetterSpacing(0.18f);
            textPaint.setTextSize(cell * 0.52f);
            canvas.drawText(label, box.centerX(), y + cell * 0.95f, textPaint);
            textPaint.setLetterSpacing(0f);

            if (type >= 0) {
                int[][] cells = SHAPES[type][0];
                int minX = 9, maxX = -9, minY = 9, maxY = -9;
                for (int[] b : cells) {
                    minX = Math.min(minX, b[0]); maxX = Math.max(maxX, b[0]);
                    minY = Math.min(minY, b[1]); maxY = Math.max(maxY, b[1]);
                }
                float mini = Math.min(panelW * 0.8f / (maxX - minX + 1),
                        (boxH - cell * 1.5f) / (maxY - minY + 1));
                float ox = box.centerX() - mini * (maxX - minX + 1) / 2f;
                float oy = y + cell * 1.25f
                        + ((boxH - cell * 1.45f) - mini * (maxY - minY + 1)) / 2f;
                for (int[] b : cells) {
                    drawBlock(canvas, ox + (b[0] - minX) * mini,
                            oy + (b[1] - minY) * mini, mini,
                            PIECE_COLORS[type], enabled ? 255 : 90, false);
                }
            } else {
                textPaint.setColor(TEXT_DIM);
                textPaint.setTextSize(cell * 0.9f);
                canvas.drawText("—", box.centerX(), box.centerY() + cell * 0.5f, textPaint);
            }
            return y + boxH + cell * 0.55f;
        }

        private float drawStat(Canvas canvas, float y, String label, String value, int color) {
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            textPaint.setLetterSpacing(0.18f);
            textPaint.setTextSize(cell * 0.5f);
            textPaint.setColor(TEXT_DIM);
            canvas.drawText(label, panelX + cell * 0.15f, y + cell * 0.55f, textPaint);
            textPaint.setLetterSpacing(0f);
            textPaint.setTextSize(cell * 1.05f);
            textPaint.setColor(color);
            canvas.drawText(value, panelX + cell * 0.15f, y + cell * 1.65f, textPaint);
            return y + cell * 2.15f;
        }

        private void drawButtons(Canvas canvas) {
            for (Btn b : buttons) {
                boolean accent = (b.id == B_DROP || b.id == B_ROTATE);
                paint.setShader(new LinearGradient(b.rect.left, b.rect.top,
                        b.rect.left, b.rect.bottom,
                        b.pressed ? 0xFF2A3670 : 0xFF1A2350,
                        b.pressed ? 0xFF1A2350 : 0xFF121A3D,
                        Shader.TileMode.CLAMP));
                canvas.drawRoundRect(b.rect, b.rect.height() * 0.28f,
                        b.rect.height() * 0.28f, paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(b.pressed ? 3.5f : 2f);
                paint.setColor(accent ? ACCENT_PINK : PANEL_BORDER);
                if (b.pressed) paint.setColor(ACCENT_CYAN);
                canvas.drawRoundRect(b.rect, b.rect.height() * 0.28f,
                        b.rect.height() * 0.28f, paint);
                paint.setStyle(Paint.Style.FILL);

                String label = b.glyph;
                if (b.id == B_PAUSE)
                    label = state == State.PLAYING ? "❚❚  PAUSAR" : "▶  JOGAR";
                textPaint.setColor(TEXT);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                if (b.caption.isEmpty()) {
                    textPaint.setTextSize(b.rect.height() * 0.36f);
                    canvas.drawText(label, b.rect.centerX(),
                            b.rect.centerY() + b.rect.height() * 0.13f, textPaint);
                } else {
                    textPaint.setTextSize(b.rect.height() * 0.42f);
                    canvas.drawText(label, b.rect.centerX(),
                            b.rect.centerY() + b.rect.height() * 0.10f, textPaint);
                    textPaint.setTextSize(b.rect.height() * 0.17f);
                    textPaint.setColor(TEXT_DIM);
                    textPaint.setLetterSpacing(0.12f);
                    canvas.drawText(b.caption, b.rect.centerX(),
                            b.rect.bottom - b.rect.height() * 0.14f, textPaint);
                    textPaint.setLetterSpacing(0f);
                }
            }
        }

        private void drawFlash(Canvas canvas) {
            if (flashText == null) return;
            long remain = flashUntil - System.currentTimeMillis();
            if (remain <= 0) { flashText = null; return; }
            float alpha = Math.min(1f, remain / 350f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            textPaint.setTextSize(cell * 1.5f);
            textPaint.setColor(ACCENT_PINK);
            textPaint.setAlpha((int) (255 * alpha));
            textPaint.setShadowLayer(cell * 0.25f, 0, 0, ACCENT_CYAN);
            canvas.drawText(flashText, boardX + cell * COLS / 2f,
                    boardY + cell * ROWS * 0.42f, textPaint);
            textPaint.clearShadowLayer();
            textPaint.setAlpha(255);
        }

        private void drawOverlay(Canvas canvas, int w, int h) {
            paint.setColor(0xFF05081A);
            paint.setAlpha(178);
            canvas.drawRect(0, 0, w, h, paint);
            paint.setAlpha(255);

            float cardW = w * 0.84f, cardH = h * 0.40f;
            RectF card = new RectF((w - cardW) / 2f, h * 0.27f,
                    (w + cardW) / 2f, h * 0.27f + cardH);
            paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                    0xFF1A2350, 0xFF12102E, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(card, w * 0.05f, w * 0.05f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                    ACCENT_CYAN, ACCENT_PINK, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(card, w * 0.05f, w * 0.05f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);

            String title, sub, btnLabel;
            if (state == State.READY) {
                title = "TETRIS NEON";
                sub = "Encaixe os blocos, complete linhas\n"
                        + "e não deixe a pilha chegar ao topo.\n\n"
                        + "Botões ou gestos: arraste para mover,\n"
                        + "toque para girar, deslize rápido p/ soltar.";
                btnLabel = "▶  JOGAR";
            } else if (state == State.PAUSED) {
                title = "PAUSADO";
                sub = "Pontos: " + score + "   •   Nível: " + level
                        + "\nLinhas: " + lines;
                btnLabel = "▶  CONTINUAR";
            } else {
                title = "FIM DE JOGO";
                sub = "Pontos: " + score + "\nRecorde: " + best
                        + "   •   Linhas: " + lines;
                btnLabel = "↺  JOGAR DE NOVO";
            }

            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            textPaint.setTextSize(w * 0.085f);
            textPaint.setShader(new LinearGradient(card.left, 0, card.right, 0,
                    ACCENT_CYAN, ACCENT_PINK, Shader.TileMode.CLAMP));
            canvas.drawText(title, card.centerX(), card.top + cardH * 0.20f, textPaint);
            textPaint.setShader(null);

            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            textPaint.setTextSize(w * 0.038f);
            textPaint.setColor(TEXT);
            float ty = card.top + cardH * 0.34f;
            for (String line : sub.split("\n")) {
                canvas.drawText(line, card.centerX(), ty, textPaint);
                ty += w * 0.052f;
            }

            float bw = cardW * 0.72f, bh = h * 0.068f;
            overlayBtn.set(card.centerX() - bw / 2f, card.bottom - bh - cardH * 0.09f,
                    card.centerX() + bw / 2f, card.bottom - cardH * 0.09f);
            paint.setShader(new LinearGradient(overlayBtn.left, overlayBtn.top,
                    overlayBtn.right, overlayBtn.bottom,
                    ACCENT_CYAN, ACCENT_PINK, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(overlayBtn, bh * 0.5f, bh * 0.5f, paint);
            paint.setShader(null);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            textPaint.setTextSize(bh * 0.42f);
            textPaint.setColor(Color.WHITE);
            canvas.drawText(btnLabel, overlayBtn.centerX(),
                    overlayBtn.centerY() + bh * 0.15f, textPaint);
        }

        // ---------------------------------------------------------- toque

        private Btn pressedBtn;
        private float downX, downY, lastX, lastY;
        private long downAt;
        private boolean boardGesture;

        private final Runnable repeat = new Runnable() {
            @Override public void run() {
                if (pressedBtn == null) return;
                if (pressedBtn.id == B_LEFT) move(-1);
                else if (pressedBtn.id == B_RIGHT) move(1);
                else if (pressedBtn.id == B_DOWN) softStep();
                else return;
                handler.postDelayed(this, 55);
            }
        };

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    downX = lastX = x; downY = lastY = y;
                    downAt = System.currentTimeMillis();
                    boardGesture = false;

                    if (state != State.PLAYING && overlayBtn.contains(x, y)) {
                        if (state == State.PAUSED) state = State.PLAYING;
                        else newGame();
                        invalidate();
                        return true;
                    }
                    if (soundBtn.contains(x, y)) {
                        muted = !muted;
                        prefs.edit().putBoolean("muted", muted).apply();
                        invalidate();
                        return true;
                    }
                    if (pauseBtn.contains(x, y)) {
                        togglePause();
                        return true;
                    }
                    for (Btn b : buttons) {
                        if (b.rect.contains(x, y)) {
                            pressedBtn = b;
                            b.pressed = true;
                            pressButton(b.id, true);
                            if (b.id == B_LEFT || b.id == B_RIGHT || b.id == B_DOWN)
                                handler.postDelayed(repeat, 190);
                            invalidate();
                            return true;
                        }
                    }
                    boardGesture = x >= boardX && x <= boardX + cell * COLS
                            && y >= boardY && y <= boardY + cell * ROWS;
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (boardGesture && state == State.PLAYING) {
                        float dx = x - lastX, dy = y - lastY;
                        float stepX = cell * 0.75f;
                        while (dx > stepX) { move(1); lastX += stepX; dx -= stepX; }
                        while (dx < -stepX) { move(-1); lastX -= stepX; dx += stepX; }
                        float stepY = cell * 0.9f;
                        while (dy > stepY) { softStep(); lastY += stepY; dy -= stepY; }
                        if (dy < -cell * 2.2f) { hold(); lastY = y; }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (pressedBtn != null) {
                        if (pressedBtn.id == B_DOWN) softDropping = false;
                        pressedBtn.pressed = false;
                        pressedBtn = null;
                        handler.removeCallbacks(repeat);
                    } else if (boardGesture && state == State.PLAYING
                            && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        long dt = System.currentTimeMillis() - downAt;
                        float totalDy = y - downY;
                        float totalDx = Math.abs(x - downX);
                        if (totalDy > cell * 3.2f && dt < 280) {
                            hardDrop(); // deslize rápido para baixo
                        } else if (dt < 260 && totalDx < cell && Math.abs(totalDy) < cell) {
                            rotate(); // toque rápido
                        }
                    }
                    boardGesture = false;
                    invalidate();
                    return true;
                }
                default:
                    return true;
            }
        }

        private void pressButton(int id, boolean fromTouch) {
            switch (id) {
                case B_LEFT: move(-1); break;
                case B_RIGHT: move(1); break;
                case B_DOWN: softDropping = true; softStep(); break;
                case B_ROTATE: rotate(); break;
                case B_DROP: hardDrop(); break;
                case B_HOLD: hold(); break;
                case B_PAUSE: togglePause(); break;
                case B_NEW: newGame(); break;
            }
        }

        private void togglePause() {
            if (state == State.PLAYING) state = State.PAUSED;
            else if (state == State.PAUSED) state = State.PLAYING;
            else newGame();
            invalidate();
        }
    }
}
