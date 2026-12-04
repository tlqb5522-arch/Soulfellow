package com.tranquoc.soulfellow.control;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;

// Bộ điều phối trung tâm. Hiện chỉ theo dõi IDLE / MOVING;
// combat, công việc, rút lui sẽ thêm vào đây ở các bước sau.
public final class CompanionController {

    private final SoulfellowEntity mob;
    private Activity activity = Activity.IDLE;

    public CompanionController(SoulfellowEntity mob) {
        this.mob = mob;
    }

    public void tick() {
        Activity next = mob.getNavigation().isInProgress() ? Activity.MOVING : Activity.IDLE;
        if (next != activity) {
            Soulfellow.LOGGER.debug("[Soulfellow] {} -> {}", activity, next);
            activity = next;
        }
    }

    public Activity getActivity() {
        return activity;
    }
}
