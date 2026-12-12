/*
 * Copyright (C) 2013 Chen Hui <calmer91@gmail.com>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.dhs0319.bills.infra.player.danmaku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.os.Build;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import androidx.annotation.RequiresApi;

import master.flame.danmaku.controller.DrawHandler;
import master.flame.danmaku.controller.DrawHandler.Callback;
import master.flame.danmaku.controller.DrawHelper;
import master.flame.danmaku.controller.IDanmakuView;
import master.flame.danmaku.controller.IDanmakuViewController;
import master.flame.danmaku.danmaku.model.BaseDanmaku;
import master.flame.danmaku.danmaku.model.IDanmakus;
import master.flame.danmaku.danmaku.model.android.DanmakuContext;
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser;
import master.flame.danmaku.danmaku.util.SystemClock;

/**
 * Surface renderer based on naaammme/DanmakuFlameMaster 1.0.6 DanmakuSurfaceView.
 * Changes: fixed Canvas backend, paired Surface operations and hardware-failure callback.
 * Source: https://github.com/naaammme/DanmakuFlameMaster/tree/1.0.6
 */
public class CanvasDanmakuView extends SurfaceView implements IDanmakuView, IDanmakuViewController, SurfaceHolder.Callback {
    private final boolean mUseHardwareCanvas;
    private volatile boolean mFailed;
    private volatile boolean mRenderingEnabled;
    private volatile Runnable mHardwareFailureListener;

    private Callback mCallback;

    private SurfaceHolder mSurfaceHolder;

    private HandlerThread mHandlerThread;

    private volatile DrawHandler handler;

    private volatile boolean isSurfaceCreated;

    private boolean mEnableDanmakuDrwaingCache = true;

    private OnDanmakuClickListener mOnDanmakuClickListener;

    private float mXOff;

    private float mYOff;

    private boolean mDanmakuVisible = true;

    protected int mDrawingThreadType = THREAD_TYPE_NORMAL_PRIORITY;

    private final Object mCanvasLock = new Object();
    private final Paint mBarPaint = new Paint();
    private volatile Rect mVideoBounds;

    private volatile boolean mResumePendingAfterSurfaceRecreated;

    public CanvasDanmakuView(Context context) {
        this(context, false);
    }

    public CanvasDanmakuView(Context context, boolean useHardwareCanvas) {
        super(context);
        mUseHardwareCanvas = useHardwareCanvas && Build.VERSION.SDK_INT >= 26;
        init();
    }

    private void init() {
        mBarPaint.setColor(Color.BLACK);
        mBarPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OVER));
        setZOrderMediaOverlay(true);
        setWillNotCacheDrawing(true);
        setDrawingCacheEnabled(false);
        setWillNotDraw(true);
        mSurfaceHolder = getHolder();
        mSurfaceHolder.addCallback(this);
        mSurfaceHolder.setFormat(PixelFormat.TRANSPARENT);
        DrawHelper.useDrawColorToClearCanvas(true, true);
    }

    public CanvasDanmakuView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CanvasDanmakuView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        mUseHardwareCanvas = false;
        init();
    }

    public void addDanmaku(BaseDanmaku item) {
        if (handler != null) {
            handler.addDanmaku(item);
        }
    }

    @Override
    public void invalidateDanmaku(BaseDanmaku item, boolean remeasure) {
        if (handler != null) {
            handler.invalidateDanmaku(item, remeasure);
        }
    }

    @Override
    public void removeAllDanmakus(boolean isClearDanmakusOnScreen) {
        if (handler != null) {
            handler.removeAllDanmakus(isClearDanmakusOnScreen);
        }
    }

    @Override
    public void removeAllLiveDanmakus() {
        if (handler != null) {
            handler.removeAllLiveDanmakus();
        }
    }

    @Override
    public IDanmakus getCurrentVisibleDanmakus() {
        if (handler != null) {
            return handler.getCurrentVisibleDanmakus();
        }

        return null;
    }

    public void setCallback(Callback callback) {
        mCallback = callback;
        if (handler != null) {
            handler.setCallback(callback);
        }
    }

    void setVideoBounds(int left, int top, int right, int bottom, int playerWidth, int playerHeight) {
        Rect bounds = mVideoBounds;
        if (bounds != null && bounds.left == left && bounds.top == top
                && bounds.right == right && bounds.bottom == bottom) return;
        // Publish a single immutable snapshot to the drawing thread.
        mVideoBounds = new Rect(left, top, right, bottom);
        if (!isViewReady()) return;
        // A player resize will redraw in surfaceChanged on the correctly sized buffer.
        Rect surface = mSurfaceHolder.getSurfaceFrame();
        if (surface.width() != playerWidth || surface.height() != playerHeight) return;
        if (mRenderingEnabled) forceRender();
        else clear();
    }

    @Override
    public void surfaceCreated(SurfaceHolder surfaceHolder) {
        isSurfaceCreated = true;
        // Hidden overlays submit their first clear in the initial surfaceChanged below.
        if (mRenderingEnabled) clear();
        if (handler != null && getWidth() > 0 && getHeight() > 0) {
            handler.notifyDispSizeChanged(getWidth(), getHeight());
        }
        DrawHandler drawHandler = handler;
        if (mResumePendingAfterSurfaceRecreated && drawHandler != null && drawHandler.isPrepared() && mDanmakuVisible && mRenderingEnabled && !mFailed) {
            mResumePendingAfterSurfaceRecreated = false;
            drawHandler.resume();
        } else if (drawHandler != null && drawHandler.isPrepared() && mRenderingEnabled && !mFailed) {
            drawHandler.forceRender();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (!mRenderingEnabled) clear();
        DrawHandler current = handler;
        if (current != null && width > 0 && height > 0) {
            current.notifyDispSizeChanged(width, height);
            // DFM invalidates measurements/tracks on resize, but does not redraw
            // a paused view. Queue the new frame after its size-change message.
            if (current.isPrepared() && mRenderingEnabled && !mFailed) current.forceRender();
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder surfaceHolder) {
        DrawHandler drawHandler = handler;
        boolean wasRendering = drawHandler != null && drawHandler.isPrepared() && !drawHandler.isStop();
        synchronized (mCanvasLock) {
            // SurfaceHolder requires all drawing to finish before this callback returns.
            isSurfaceCreated = false;
        }
        if (wasRendering) {
            mResumePendingAfterSurfaceRecreated = true;
            drawHandler.pause();
        }
    }

    @Override
    public void release() {
        mHardwareFailureListener = null;
        mRenderingEnabled = false;
        stop();
    }

    @Override
    public void stop() {
        stopDraw();
    }

    private synchronized void stopDraw() {
        mResumePendingAfterSurfaceRecreated = false;
        if (handler != null) {
            handler.quit();
            handler = null;
        }
        HandlerThread handlerThread = this.mHandlerThread;
        mHandlerThread = null;
        if (handlerThread != null) {
            // DFM's queued QUIT releases the cache thread and parser. Immediate
            // quit can discard that message when the drawing thread is busy.
            handlerThread.quitSafely();
            try {
                if (Thread.currentThread() != handlerThread) handlerThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    protected synchronized Looper getLooper(int type) {
        if (mHandlerThread != null) {
            mHandlerThread.quit();
            mHandlerThread = null;
        }

        int priority;
        switch (type) {
            case THREAD_TYPE_MAIN_THREAD:
                return Looper.getMainLooper();
            case THREAD_TYPE_HIGH_PRIORITY:
                priority = android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY;
                break;
            case THREAD_TYPE_LOW_PRIORITY:
                priority = android.os.Process.THREAD_PRIORITY_LOWEST;
                break;
            case THREAD_TYPE_NORMAL_PRIORITY:
            default:
                priority = android.os.Process.THREAD_PRIORITY_DEFAULT;
                break;
        }
        String threadName = "DFM Handler Thread #" + priority;
        mHandlerThread = new HandlerThread(threadName, priority);
        mHandlerThread.start();
        return mHandlerThread.getLooper();
    }

    private void prepare() {
        if (handler == null) {
            handler = new DrawHandler(getLooper(mDrawingThreadType), this, mDanmakuVisible);
        }
    }

    @Override
    public void prepare(BaseDanmakuParser parser, DanmakuContext config) {
        prepare();
        handler.setConfig(config);
        handler.setParser(parser);
        handler.setCallback(mCallback);
        handler.prepare();
    }

    @Override
    public boolean isPrepared() {
        return handler != null && handler.isPrepared();
    }

    @Override
    public DanmakuContext getConfig() {
        if (handler == null) {
            return null;
        }
        return handler.getConfig();
    }

    @Override
    public void showFPS(boolean show) {
        // Application renderer intentionally has no FPS/debug overlay.
    }

    @Override
    public long drawDanmakus() {
        if (!mRenderingEnabled || mFailed || !isViewReady()) return 0;
        if (!isShown()) return -1;
        long started = SystemClock.uptimeMillis();
        synchronized (mCanvasLock) {
            if (!mRenderingEnabled || mFailed) return 0;
            Canvas canvas = acquireCanvas();
            if (canvas == null) return 0;
            try {
                DrawHandler current = handler;
                if (current != null && current.isPrepared()) {
                    // DFM DrawTask already clears the full canvas on each frame.
                    current.draw(canvas);
                } else {
                    DrawHelper.clearCanvas(canvas);
                }
            } catch (RuntimeException error) {
                handleCanvasFailure();
            } finally {
                postCanvas(canvas);
            }
        }
        return SystemClock.uptimeMillis() - started;
    }

    /** All parser mutations and engine notifications run on the drawing thread. */
    void dispatch(Runnable action) {
        DrawHandler current = handler;
        if (current != null && !mFailed) current.post(action);
    }

    void updateRendering(boolean visible, boolean playing, long positionMs,
            master.flame.danmaku.danmaku.model.DanmakuTimer timer) {
        mRenderingEnabled = visible;
        DrawHandler current = handler;
        if (current == null || mFailed) return;
        // Align without seek: hiding must not reset DFM's visible-item/track state.
        timer.update(positionMs);
        if (!visible) {
            mResumePendingAfterSurfaceRecreated = false;
            current.pause();
            clear();
        } else if (playing) {
            if (isViewReady()) {
                mResumePendingAfterSurfaceRecreated = false;
                // START supplies the resume position without DrawTask.seek(), which
                // would discard comments that started before the current position.
                current.obtainMessage(DrawHandler.START, Long.valueOf(positionMs)).sendToTarget();
            } else {
                mResumePendingAfterSurfaceRecreated = true;
            }
        } else {
            current.pause();
            current.post(() -> {
                // PAUSE may resync a waiting engine using its old wall-clock base.
                // Restore the paused player position after PAUSE has completed.
                timer.update(positionMs);
                if (mRenderingEnabled && !mFailed) current.forceRender();
            });
        }
    }

    void itemsChanged() {
        DrawHandler current = handler;
        if (current == null || !current.isPrepared()) return;
        current.drawTask.requestClear();
        if (mRenderingEnabled) current.forceRender();
    }

    void textStyleChanged() {
        DrawHandler current = handler;
        if (current == null || !current.isPrepared()) return;
        current.drawTask.requestClearRetainer();
        itemsChanged();
    }

    void resetItems() {
        DrawHandler current = handler;
        if (current == null || !current.isPrepared()) return;
        current.removeAllDanmakus(true);
        // Clear the old subset, tracks and filter flags. A zero render cutoff keeps
        // already-active comments eligible after a seek or a source replacement.
        current.drawTask.seek(0L);
        current.drawTask.requestClear();
    }

    public void setHardwareFailureListener(Runnable listener) {
        mHardwareFailureListener = listener;
    }

    public void toggle() {
        if (isSurfaceCreated) {
            if (handler == null) {
                start();
            } else if (handler.isStop()) {
                resume();
            } else {
                pause();
            }
        }
    }

    @Override
    public void pause() {
        mResumePendingAfterSurfaceRecreated = false;
        if (handler != null) {
            handler.pause();
        }
    }

    @Override
    public void resume() {
        if (mFailed || !mRenderingEnabled) return;
        if (handler != null && handler.isPrepared()) {
            if (isViewReady()) {
                mResumePendingAfterSurfaceRecreated = false;
                handler.resume();
            } else {
                mResumePendingAfterSurfaceRecreated = true;
            }
        } else if (handler == null) {
            restart();
        }
    }

    @Override
    public boolean isPaused() {
        if (handler != null) {
            return handler.isStop();
        }
        return false;
    }

    public void restart() {
        stop();
        start();
    }

    @Override
    public void start() {
        start(0);
    }

    @Override
    public void start(long postion) {
        if (handler == null) {
            prepare();
        } else {
            handler.removeCallbacksAndMessages(null);
        }
        handler.obtainMessage(DrawHandler.START, postion).sendToTarget();
    }

    public void seekTo(Long ms) {
        if (handler != null) {
            handler.seekTo(ms);
        }
    }

    public void enableDanmakuDrawingCache(boolean enable) {
        mEnableDanmakuDrwaingCache = enable;
    }

    @Override
    public boolean isDanmakuDrawingCacheEnabled() {
        return mEnableDanmakuDrwaingCache;
    }

    @Override
    public boolean isViewReady() {
        return isSurfaceCreated && mSurfaceHolder != null && mSurfaceHolder.getSurface().isValid();
    }

    @Override
    public int getViewWidth() {
        return super.getWidth();
    }

    @Override
    public int getViewHeight() {
        return super.getHeight();
    }

    @Override
    public View getView() {
        return this;
    }

    @Override
    public void show() {
        showAndResumeDrawTask(null);
    }

    @Override
    public void showAndResumeDrawTask(Long position) {
        mDanmakuVisible = true;
        if (handler == null) {
            return;
        }
        handler.showDanmakus(position);
    }

    @Override
    public void hide() {
        mDanmakuVisible = false;
        if (handler == null) {
            return;
        }
        handler.hideDanmakus(false);
    }

    @Override
    public long hideAndPauseDrawTask() {
        mDanmakuVisible = false;
        mResumePendingAfterSurfaceRecreated = false;
        if (handler == null) {
            return 0;
        }
        return handler.hideDanmakus(true);
    }

    @Override
    public void setOnDanmakuClickListener(OnDanmakuClickListener listener) {
        mOnDanmakuClickListener = listener;
    }

    @Override
    public void setOnDanmakuClickListener(OnDanmakuClickListener listener, float xOff, float yOff) {
        mOnDanmakuClickListener = listener;
        mXOff = xOff;
        mYOff = yOff;
    }

    @Override
    public OnDanmakuClickListener getOnDanmakuClickListener() {
        return mOnDanmakuClickListener;
    }

    @Override
    public float getXOff() {
        return mXOff;
    }

    @Override
    public float getYOff() {
        return mYOff;
    }

    @Override
    public void forceRender() {
        DrawHandler drawHandler = handler;
        if (drawHandler != null) {
            drawHandler.forceRender();
        }
    }

    @Override
    public void clear() {
        if (!isViewReady()) {
            return;
        }
        synchronized (mCanvasLock) {
            Canvas canvas = acquireCanvas();
            if (canvas != null) {
                try {
                    DrawHelper.clearCanvas(canvas);
                } catch (RuntimeException error) {
                    handleCanvasFailure();
                } finally {
                    postCanvas(canvas);
                }
            }
        }
    }

    @Override
    public boolean isShown() {
        return mDanmakuVisible && super.isShown();
    }

    @Override
    public void setDrawingThreadType(int type) {
        mDrawingThreadType = type;
    }

    @Override
    public long getCurrentTime() {
        if (handler != null) {
            return handler.getCurrentTime();
        }
        return 0;
    }

    @Override
    public void clearDanmakusOnScreen() {
        if (handler != null) {
            handler.clearDanmakusOnScreen();
        }
    }

    protected Canvas acquireCanvas() {
        if (!isViewReady() || mFailed) return null;
        try {
            return lockSurfaceCanvas();
        } catch (RuntimeException error) {
            handleCanvasFailure();
            return null;
        }
    }

    /** Protected only to allow Surface failure injection in instrumentation tests. */
    protected Canvas lockSurfaceCanvas() {
        if (mUseHardwareCanvas && Build.VERSION.SDK_INT >= 26) return lockHardwareCanvas();
        return mSurfaceHolder.lockCanvas();
    }

    @RequiresApi(26)
    private Canvas lockHardwareCanvas() {
        return mSurfaceHolder.lockHardwareCanvas();
    }

    // The overlay Surface punches through the entire window, beyond the smaller video
    // Surface. DFM clears each frame, so fill the gaps behind comments even on clear().
    private void drawVideoBars(Canvas canvas) {
        Rect bounds = mVideoBounds;
        if (bounds == null) return;
        int width = canvas.getWidth();
        int height = canvas.getHeight();
        if (bounds.left > 0) canvas.drawRect(0, 0, bounds.left, height, mBarPaint);
        if (bounds.right < width) canvas.drawRect(bounds.right, 0, width, height, mBarPaint);
        if (bounds.top > 0) canvas.drawRect(0, 0, width, bounds.top, mBarPaint);
        if (bounds.bottom < height) canvas.drawRect(0, bounds.bottom, width, height, mBarPaint);
    }

    protected boolean postCanvas(Canvas canvas) {
        try {
            try {
                drawVideoBars(canvas);
            } finally {
                // Every successful lock must be paired, including concurrent Surface teardown.
                mSurfaceHolder.unlockCanvasAndPost(canvas);
            }
            return true;
        } catch (RuntimeException error) {
            handleCanvasFailure();
            return false;
        }
    }

    private void handleCanvasFailure() {
        // A destroyed Surface is an ordinary lifecycle event, not a backend failure.
        if (!isSurfaceCreated || !mSurfaceHolder.getSurface().isValid()) return;
        if (!mUseHardwareCanvas || mFailed) return;
        mFailed = true;
        DrawHandler current = handler;
        if (current != null) current.pause();
        // The host replaces the entire view/Surface; never mix backends on this Surface.
        post(() -> {
            Runnable listener = mHardwareFailureListener;
            if (listener != null) listener.run();
        });
    }
}
