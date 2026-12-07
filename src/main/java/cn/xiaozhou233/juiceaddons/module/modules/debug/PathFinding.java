package cn.xiaozhou233.juiceaddons.module.modules.debug;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.pathfinding.PathPlanner;
import cn.xiaozhou233.juiceaddons.pathfinding.PathSettings;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Debug pathfinder: D* Lite with Theta* smoothing, rendered as world lines.
 */
@Environment(EnvType.CLIENT)
public class PathFinding extends Module {

    private static final int PATH_COLOR = 0xFF3DFF7A;
    private static final int UNKNOWN_COLOR = 0xFFFFB300;
    private static final int TARGET_KNOWN_COLOR = 0xFFFFC400;
    private static final int TARGET_UNKNOWN_COLOR = 0xFFFFB300;
    private static final int NODE_COLOR = 0x6633CCFF;

    private static final float TARGET_STROKE = 1.5F;
    private static final float NODE_SIZE = 3.0F;
    private static final float FRONTIER_SIZE = 5.0F;
    private static final int MAX_RENDERED_NODES = 512;
    private static final int MAX_DASHES = 256;
    private static final double VERTICAL_SEGMENT_THRESHOLD = 0.6D;

    private final BooleanSetting renderPath = addSetting(new BooleanSetting(
            "renderPath",
            "Render Path",
            "Draw the path line in the world.",
            "Display",
            true
    ));

    private final BooleanSetting renderNodes = addSetting(new BooleanSetting(
            "renderNodes",
            "Render Search Nodes",
            "Draw the nodes expanded by the D* Lite search.",
            "Display",
            false
    ));

    private final NumberSetting lineWidth = addSetting(NumberSetting.decimal(
            "lineWidth",
            "Line Width",
            "Width of the drawn path line.",
            "Display",
            2.0D,
            1.0D,
            6.0D,
            0.5D
    ));

    private final NumberSetting searchRadius = addSetting(NumberSetting.integer(
            "searchRadius",
            "Search Radius",
            "Extra horizontal room the path may take around the straight line.",
            "Search",
            32,
            8,
            128
    ));

    private final NumberSetting maxTargetDistance = addSetting(NumberSetting.integer(
            "maxTargetDistance",
            "Max Target Distance",
            "Targets farther than this are rejected.",
            "Search",
            256,
            32,
            512
    ));

    private final NumberSetting maxFall = addSetting(NumberSetting.integer(
            "maxFall",
            "Max Fall",
            "Maximum blocks the path may drop down in one step.",
            "Search",
            3,
            0,
            4
    ));

    private final NumberSetting jumpHeight = addSetting(NumberSetting.decimal(
            "jumpHeight",
            "Jump Height",
            "Maximum climbable height; 0 = automatic from vanilla / Jump Boost.",
            "Search",
            0.0D,
            0.0D,
            8.0D,
            0.5D
    ));

    private final BooleanSetting useJumpBoost = addSetting(new BooleanSetting(
            "useJumpBoost",
            "Use Jump Boost",
            "Allow the Jump Boost effect to raise the maximum climbable step height.",
            "Search",
            true
    ));

    private final BooleanSetting estimateThroughUnknown = addSetting(new BooleanSetting(
            "estimateThroughUnknown",
            "Estimate Through Unknown",
            "Draw an estimated dashed line when the target is in an unloaded chunk.",
            "Search",
            true
    ));

    private final NumberSetting maxUnknownDistance = addSetting(NumberSetting.integer(
            "maxUnknownDistance",
            "Max Unknown Distance",
            "Maximum length of the estimated segment through unloaded chunks.",
            "Search",
            96,
            0,
            256
    ));

    private final BooleanSetting thetaSmoothing = addSetting(new BooleanSetting(
            "thetaSmoothing",
            "Theta* Smoothing",
            "Shortcut the grid path with line-of-sight checks.",
            "Optimization",
            true
    ));

    private final BooleanSetting roadGuidance = addSetting(new BooleanSetting(
            "roadGuidance",
            "Road Guidance",
            "Prefer flat open areas and wide roads.",
            "Optimization",
            true
    ));

    private final NumberSetting roadWeight = addSetting(NumberSetting.decimal(
            "roadWeight",
            "Road Weight",
            "Extra cost for narrow or broken terrain.",
            "Optimization",
            0.35D,
            0.0D,
            1.0D,
            0.05D
    ));

    private final BooleanSetting clearanceField = addSetting(new BooleanSetting(
            "clearanceField",
            "Clearance Field",
            "Prefer paths that stay away from walls.",
            "Optimization",
            true
    ));

    private final NumberSetting clearanceRadius = addSetting(NumberSetting.integer(
            "clearanceRadius",
            "Clearance Radius",
            "Desired distance from walls.",
            "Optimization",
            2,
            1,
            4
    ));

    private final NumberSetting clearanceWeight = addSetting(NumberSetting.decimal(
            "clearanceWeight",
            "Clearance Weight",
            "Extra cost for hugging walls or narrow passages.",
            "Optimization",
            0.5D,
            0.0D,
            1.0D,
            0.05D
    ));

    public PathFinding() {
        super("PathFinding",
                "D* Lite pathfinding with Theta* smoothing and path rendering.",
                ModuleCategory.DEBUG,
                false);

        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderGizmos());
        PathPlanner.get();
    }

    @Override
    public void tick() {
        PathPlanner planner = PathPlanner.get();
        planner.setCollectExpandedNodes(this.isEnabled() && this.renderNodes.get());
        planner.tick(this.isEnabled(), this.settingsSnapshot());
    }

    /** Current path search options, shared with modules such as PathWalker. */
    public PathSettings settingsSnapshot() {
        return new PathSettings(
                (int) Math.round(this.searchRadius.get()),
                (int) Math.round(this.maxTargetDistance.get()),
                (int) Math.round(this.maxFall.get()),
                this.useJumpBoost.get(),
                this.thetaSmoothing.get(),
                this.roadGuidance.get(),
                this.roadWeight.get(),
                this.clearanceField.get(),
                (int) Math.round(this.clearanceRadius.get()),
                this.clearanceWeight.get(),
                this.estimateThroughUnknown.get(),
                (int) Math.round(this.maxUnknownDistance.get()),
                this.jumpHeight.get()
        );
    }

    @Override
    protected void onEnable() {
        PathPlanner.get().requestReplan();
    }

    @Override
    protected void onDisable() {
        PathPlanner.get().clearRenderPath();
    }

    private void renderGizmos() {
        if (!this.isEnabled() || !this.renderPath.get()) {
            return;
        }

        PathPlanner planner = PathPlanner.get();

        try {
            float width = this.lineWidth.get().floatValue();

            List<Vec3> points = planner.getWaypoints();
            for (int index = 0; index + 1 < points.size(); index++) {
                drawPathSegment(points.get(index), points.get(index + 1), width);
            }

            List<Vec3> unknown = planner.getUnknownSegment();
            if (unknown.size() >= 2) {
                drawDashed(unknown.get(0), unknown.get(1), UNKNOWN_COLOR, width);
            }

            BlockPos target = planner.getTarget();
            if (target != null) {
                int color = planner.isTargetLoaded() ? TARGET_KNOWN_COLOR : TARGET_UNKNOWN_COLOR;
                Gizmos.cuboid(target, GizmoStyle.stroke(color, TARGET_STROKE))
                        .setAlwaysOnTop();

                Vec3 base = Vec3.atBottomCenterOf(target);
                Gizmos.line(base, base.add(0.0D, 3.0D, 0.0D), color, 1.0F)
                        .setAlwaysOnTop();
            }

            if (this.renderNodes.get()) {
                List<BlockPos> nodes = planner.getExpandedNodes();
                int limit = Math.min(nodes.size(), MAX_RENDERED_NODES);
                for (int index = 0; index < limit; index++) {
                    Gizmos.point(Vec3.atBottomCenterOf(nodes.get(index)), NODE_COLOR, NODE_SIZE)
                            .setAlwaysOnTop();
                }
            }

            Vec3 frontier = planner.getFrontierMarker();
            if (frontier != null) {
                Gizmos.point(frontier, UNKNOWN_COLOR, FRONTIER_SIZE).setAlwaysOnTop();
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("PathFinding failed to submit gizmos", exception);
        }
    }

    /**
     * Straight segments are fine for walking. Jumps and falls are drawn as an
     * L so the line does not cut through the step/cliff the player has to jump
     * over or drop down.
     */
    private static void drawPathSegment(Vec3 from, Vec3 to, float width) {
        double dy = to.y - from.y;

        if (Math.abs(dy) <= VERTICAL_SEGMENT_THRESHOLD) {
            Gizmos.line(from, to, PATH_COLOR, width).setAlwaysOnTop();
            return;
        }

        Vec3 corner = dy > 0.0D
                ? new Vec3(from.x, to.y, from.z)
                : new Vec3(to.x, from.y, to.z);

        Gizmos.line(from, corner, PATH_COLOR, width).setAlwaysOnTop();
        Gizmos.line(corner, to, PATH_COLOR, width).setAlwaysOnTop();
    }

    private static void drawDashed(Vec3 from, Vec3 to, int color, float width) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);

        if (length < 1.0E-4D) {
            return;
        }

        int dashes = Math.max(1, Math.min(MAX_DASHES, (int) Math.ceil(length)));
        double step = length / dashes;

        for (int index = 0; index < dashes; index++) {
            double start = index * step;
            double end = Math.min(length, start + step * 0.55D);

            Vec3 dashStart = new Vec3(
                    from.x + dx * (start / length),
                    from.y + dy * (start / length),
                    from.z + dz * (start / length)
            );
            Vec3 dashEnd = new Vec3(
                    from.x + dx * (end / length),
                    from.y + dy * (end / length),
                    from.z + dz * (end / length)
            );

            Gizmos.line(dashStart, dashEnd, color, width).setAlwaysOnTop();
        }
    }
}
