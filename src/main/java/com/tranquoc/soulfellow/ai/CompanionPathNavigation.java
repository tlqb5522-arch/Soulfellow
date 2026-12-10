package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;

// A6b: tìm đường mặt đất của Companion, giống GroundPathNavigation của 26.3 nhưng dùng CompanionNodeEvaluator.
// Beta 1: hai ô liền nhau trên đường cách nhau từ 2 ô trở lên theo một hướng là cú nhảy qua hố;
//         GapJump đứng vào chỗ lấy đà rồi nhảy (CompanionMoveControl điều khiển), xong thì đi tiếp như thường.
public class CompanionPathNavigation extends GroundPathNavigation {

    public CompanionPathNavigation(final Mob mob, final Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(final int maxVisitedNodes) {
        this.nodeEvaluator = new CompanionNodeEvaluator();
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    @Override
    protected void followThePath() {
        if (this.mob instanceof SoulfellowEntity companion && this.path != null) {
            if (companion.isFarmSafeMode()) {
                companion.getGapJump().cancel(companion);
                super.followThePath();
                return;
            }
            GapJump jump = companion.getGapJump();
            if (jump.isActive()) {
                if (jump.isAirborne() || jump.follows(this.path)) {
                    return;
                }
                jump.cancel(companion);
            }
            Path current = this.path;
            int i = current.getNextNodeIndex();
            if (i > 0 && i < current.getNodeCount()) {
                Node prev = current.getNode(i - 1);
                Node next = current.getNode(i);
                int dx = next.x - prev.x;
                int dz = next.z - prev.z;
                if ((dx == 0) != (dz == 0) && Math.max(Math.abs(dx), Math.abs(dz)) >= 2) {
                    if (!jump.begin(companion, prev, next)) {
                        this.stop(); // chỗ nhảy đã đổi (khối bị đặt / phá): tính đường khác
                    }
                    return;
                }
            }
        }
        super.followThePath();
    }

    @Override
    public void stop() {
        super.stop();
        if (this.mob instanceof SoulfellowEntity companion && !companion.getGapJump().isAirborne()) {
            companion.getGapJump().cancel(companion);
        }
    }
}
