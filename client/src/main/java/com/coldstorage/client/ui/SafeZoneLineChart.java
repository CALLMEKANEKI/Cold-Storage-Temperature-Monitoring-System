package com.coldstorage.client.ui;

import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.shape.Rectangle;

/**
 * Biểu đồ đường tắt animation realtime, hỗ trợ tô nhẹ vùng an toàn giữa ngưỡng min và max.
 */
final class SafeZoneLineChart extends LineChart<Number, Number> {
    private final Rectangle safeZone = new Rectangle();
    private Double minSafe;
    private Double maxSafe;

    SafeZoneLineChart(NumberAxis xAxis, NumberAxis yAxis) {
        super(xAxis, yAxis);
        xAxis.setAnimated(false);
        yAxis.setAnimated(false);
        setAnimated(false);
        setCreateSymbols(false);
        setLegendVisible(true);
        safeZone.getStyleClass().add("chart-safe-zone");
        safeZone.setMouseTransparent(true);
        safeZone.setVisible(false);
    }

    void setSafeRange(Double minTemp, Double maxTemp) {
        this.minSafe = minTemp;
        this.maxSafe = maxTemp;
        requestChartLayout();
    }

    @Override
    protected void layoutPlotChildren() {
        super.layoutPlotChildren();
        if (minSafe == null || maxSafe == null || minSafe >= maxSafe) {
            safeZone.setVisible(false);
            return;
        }
        if (!getPlotChildren().contains(safeZone)) {
            getPlotChildren().add(0, safeZone);
        } else {
            safeZone.toBack();
        }
        double plotW = getXAxis().getWidth();
        double plotH = getYAxis().getHeight();
        double topY = getYAxis().getDisplayPosition(maxSafe);
        double bottomY = getYAxis().getDisplayPosition(minSafe);
        double y1 = Math.max(0, Math.min(plotH, Math.min(topY, bottomY)));
        double y2 = Math.max(0, Math.min(plotH, Math.max(topY, bottomY)));
        safeZone.setX(0);
        safeZone.setY(y1);
        safeZone.setWidth(Math.max(0, plotW));
        safeZone.setHeight(Math.max(0, y2 - y1));
        safeZone.setVisible(y2 > y1 && plotW > 0);
    }
}
