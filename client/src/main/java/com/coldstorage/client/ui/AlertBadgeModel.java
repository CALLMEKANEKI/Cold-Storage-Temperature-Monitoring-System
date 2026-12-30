package com.coldstorage.client.ui;

import com.coldstorage.client.model.Alert;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Theo dõi các cảnh báo đang ACTIVE (chưa ai xác nhận) để hiện chấm đỏ + số trên mục "Cảnh báo"
 * và quyết định cảnh báo nào là mới để đẩy thông báo. Không phụ thuộc JavaFX nên test được.
 */
public final class AlertBadgeModel {

    private final Set<Long> active = new LinkedHashSet<>();
    private final Set<Long> seen = new HashSet<>();

    /** Số cảnh báo cần xử lý (ACTIVE). */
    public int count() {
        return active.size();
    }

    /** Thay toàn bộ danh sách (lúc kết nối hoặc tải lại). Không coi cảnh báo trong danh sách là mới. */
    public void replace(Collection<Alert> alerts) {
        active.clear();
        for (Alert a : alerts) {
            seen.add(a.id());
            if (a.status() == Alert.Status.ACTIVE) {
                active.add(a.id());
            }
        }
    }

    /** Sự kiện alert.raised. Trả về true nếu đây là cảnh báo mới nên đẩy thông báo. */
    public boolean onRaised(Alert alert) {
        boolean isNew = seen.add(alert.id());
        if (alert.status() == Alert.Status.ACTIVE) {
            active.add(alert.id());
        }
        return isNew && alert.status() == Alert.Status.ACTIVE;
    }

    /** Sự kiện alert.updated (ACK, RESOLVED...): hết ACTIVE thì bớt khỏi số đếm. */
    public void onUpdated(Alert alert) {
        seen.add(alert.id());
        if (alert.status() == Alert.Status.ACTIVE) {
            active.add(alert.id());
        } else {
            active.remove(alert.id());
        }
    }
}
