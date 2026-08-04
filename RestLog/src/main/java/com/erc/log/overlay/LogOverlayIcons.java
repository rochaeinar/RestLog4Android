package com.erc.log.overlay;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * The two affordances of the panel, drawn on a {@link Canvas} rather than shipped as
 * drawable resources: the library adds no resources of its own, and a hand-drawn shape
 * cannot fall back to a missing glyph the way a unicode arrow can on an old device.
 * <p>
 * Both icons take their colour at runtime so the view can brighten them while the gesture
 * they announce is in progress.
 */
final class LogOverlayIcons {

    private LogOverlayIcons() {
    }

    /** Shared plumbing: a stroked/filled shape that can be recoloured in place. */
    private abstract static class BaseIcon extends Drawable {

        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int intrinsicWidth;
        private final int intrinsicHeight;

        BaseIcon(int color, int intrinsicWidth, int intrinsicHeight) {
            this.intrinsicWidth = intrinsicWidth;
            this.intrinsicHeight = intrinsicHeight;
            paint.setColor(color);
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        public int getIntrinsicWidth() {
            return intrinsicWidth;
        }

        @Override
        public int getIntrinsicHeight() {
            return intrinsicHeight;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * The drag grip: two columns of three dots, the shape Android uses everywhere to mean
     * "you can move this". Sits at the left of the header, over the area that accepts the
     * drag, so the gesture is discoverable without a hint.
     */
    static final class Grip extends BaseIcon {

        private static final int COLUMNS = 2;
        private static final int ROWS = 3;

        private final float dotRadius;
        private final float spacing;

        Grip(int color, float dotRadius, float spacing) {
            super(color,
                    (int) Math.ceil(COLUMNS * 2 * dotRadius + (COLUMNS - 1) * spacing),
                    (int) Math.ceil(ROWS * 2 * dotRadius + (ROWS - 1) * spacing));
            this.dotRadius = dotRadius;
            this.spacing = spacing;
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float step = 2 * dotRadius + spacing;
            // Centre the grid inside whatever bounds the layout handed us.
            float left = bounds.exactCenterX() - (COLUMNS - 1) * step / 2f;
            float top = bounds.exactCenterY() - (ROWS - 1) * step / 2f;

            for (int column = 0; column < COLUMNS; column++) {
                for (int row = 0; row < ROWS; row++) {
                    canvas.drawCircle(left + column * step, top + row * step, dotRadius, paint);
                }
            }
        }
    }

    /**
     * The resize affordance: a double-headed diagonal arrow pointing at the corner it
     * drags, which is the conventional "grab here to resize" mark.
     */
    static final class ResizeArrow extends BaseIcon {

        private final float strokeWidth;
        private final Path path = new Path();

        ResizeArrow(int color, int size, float strokeWidth) {
            super(color, size, size);
            this.strokeWidth = strokeWidth;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            // Inset by half the stroke so the round caps stay inside the bounds.
            float inset = strokeWidth / 2f;
            float startX = bounds.left + inset;
            float startY = bounds.top + inset;
            float endX = bounds.right - inset;
            float endY = bounds.bottom - inset;
            float head = Math.min(endX - startX, endY - startY) * 0.4f;

            path.reset();
            // The shaft, top-left to bottom-right.
            path.moveTo(startX, startY);
            path.lineTo(endX, endY);
            // Arrow head pointing at the bottom-right corner.
            path.moveTo(endX, endY);
            path.lineTo(endX - head, endY);
            path.moveTo(endX, endY);
            path.lineTo(endX, endY - head);
            // And the opposite one, so it reads as a two-way resize rather than a move.
            path.moveTo(startX, startY);
            path.lineTo(startX + head, startY);
            path.moveTo(startX, startY);
            path.lineTo(startX, startY + head);

            canvas.drawPath(path, paint);
        }
    }

    /** Idle tint of both icons: visible, but quieter than the log text. */
    static final int COLOR_IDLE = Color.parseColor("#8A8A8A");

    /** Tint while the gesture is in progress. */
    static final int COLOR_ACTIVE = Color.WHITE;
}
