package com.coldstorage.client.ui;

import java.util.List;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Bounds;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/**
 * Tiện ích chuyển động theo chuẩn Animate UI (ease-out mượt, trượt tab/indicator, press feedback).
 */
public final class UiMotion {
    /** Đường cong ease-out (cubic-bezier(0.22, 1, 0.36, 1)) cho cảm giác nhanh ở đầu và êm ở cuối. */
    public static final Interpolator EASE_OUT = Interpolator.SPLINE(0.22, 1, 0.36, 1);
    private static final String ENTER_ANIM_KEY = "uiMotion.enterAnim";
    private static final String INDICATOR_ANIM_KEY = "uiMotion.indicatorAnim";

    private UiMotion() {}

    /** Hiệu ứng chuyển màn hình: fade-in kết hợp trượt lên 10px trong 200ms (hủy anim cũ nếu bấm liên tục). */
    public static void enterScreen(Node node) {
        if (node == null) {
            return;
        }
        Object prev = node.getProperties().get(ENTER_ANIM_KEY);
        if (prev instanceof Animation anim) {
            anim.stop();
        }
        node.setCache(true);
        node.setCacheHint(CacheHint.SPEED);
        node.setOpacity(0);
        node.setTranslateY(10);

        FadeTransition fade = new FadeTransition(Duration.millis(200), node);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setInterpolator(EASE_OUT);

        TranslateTransition slide = new TranslateTransition(Duration.millis(200), node);
        slide.setFromY(10);
        slide.setToY(0);
        slide.setInterpolator(EASE_OUT);

        ParallelTransition transition = new ParallelTransition(fade, slide);
        transition.setOnFinished(e -> {
            node.setCache(false);
            node.setOpacity(1);
            node.setTranslateY(0);
            node.getProperties().remove(ENTER_ANIM_KEY);
        });
        node.getProperties().put(ENTER_ANIM_KEY, transition);
        transition.play();
    }

    /** Trượt ô đánh dấu tab đang chọn trên sidebar tới vị trí nút mới. */
    public static void slideIndicator(Region indicator, Node targetButton, boolean animate) {
        if (indicator == null || targetButton == null) {
            return;
        }
        Bounds b = targetButton.getBoundsInParent();
        if (b.getHeight() <= 0 || b.getWidth() <= 0) {
            return;
        }
        indicator.setVisible(true);
        indicator.resize(b.getWidth(), b.getHeight());
        indicator.setTranslateX(b.getMinX());

        Object prev = indicator.getProperties().get(INDICATOR_ANIM_KEY);
        if (prev instanceof Animation anim) {
            anim.stop();
        }
        if (!animate) {
            indicator.setTranslateY(b.getMinY());
            return;
        }
        TranslateTransition move = new TranslateTransition(Duration.millis(200), indicator);
        move.setToY(b.getMinY());
        move.setInterpolator(EASE_OUT);
        indicator.getProperties().put(INDICATOR_ANIM_KEY, move);
        move.play();
    }

    /** Xuất hiện lần lượt các thẻ KPI/card (staggered 35ms/thẻ). */
    public static void staggerCards(List<? extends Node> cards) {
        if (cards == null) {
            return;
        }
        for (int i = 0; i < cards.size(); i++) {
            Node card = cards.get(i);
            card.setOpacity(0);
            card.setTranslateY(10);

            Duration delay = Duration.millis(i * 35.0);
            FadeTransition fade = new FadeTransition(Duration.millis(200), card);
            fade.setFromValue(0);
            fade.setToValue(1);
            fade.setDelay(delay);
            fade.setInterpolator(EASE_OUT);

            TranslateTransition slide = new TranslateTransition(Duration.millis(200), card);
            slide.setFromY(10);
            slide.setToY(0);
            slide.setDelay(delay);
            slide.setInterpolator(EASE_OUT);

            new ParallelTransition(fade, slide).play();
        }
    }

    /** Phản hồi khi nhấn nút (spring.press): thu nhẹ 0.97 rồi trả về 1.0. */
    public static void installPressFeedback(Node node) {
        if (node == null) {
            return;
        }
        node.setOnMousePressed(e -> animateScale(node, 0.97, 85));
        node.setOnMouseReleased(e -> animateScale(node, 1.0, 110));
        node.setOnMouseExited(e -> {
            if (node.getScaleX() != 1.0) {
                animateScale(node, 1.0, 110);
            }
        });
    }

    private static void animateScale(Node node, double target, double millis) {
        ScaleTransition scale = new ScaleTransition(Duration.millis(millis), node);
        scale.setToX(target);
        scale.setToY(target);
        scale.setInterpolator(EASE_OUT);
        scale.play();
    }
}
