package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Immutable options for a path search.
 *
 * <p>Use {@link #builder()} or {@link #defaults()} from external modules.
 * The debug module still constructs the record directly from its ClickGUI
 * settings, which keeps both paths using the same immutable type.</p>
 */
@Environment(EnvType.CLIENT)
public record PathSettings(
        int searchRadius,
        int maxTargetDistance,
        int maxFall,
        boolean useJumpBoost,
        boolean thetaSmoothing,
        boolean roadGuidance,
        double roadWeight,
        boolean clearanceField,
        int clearanceRadius,
        double clearanceWeight,
        boolean estimateThroughUnknown,
        int maxUnknownDistance,
        double jumpHeight
) {

    public PathSettings {
        searchRadius = clamp(searchRadius, 8, 128);
        maxTargetDistance = clamp(maxTargetDistance, 32, 512);
        maxFall = clamp(maxFall, 0, 4);
        roadWeight = clamp(roadWeight, 0.0D, 1.0D);
        clearanceRadius = clamp(clearanceRadius, 1, 4);
        clearanceWeight = clamp(clearanceWeight, 0.0D, 1.0D);
        maxUnknownDistance = clamp(maxUnknownDistance, 0, 256);
        jumpHeight = clamp(jumpHeight, 0.0D, 8.0D);
    }

    public static PathSettings defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static final class Builder {
        private int searchRadius = 32;
        private int maxTargetDistance = 256;
        private int maxFall = 3;
        private boolean useJumpBoost = true;
        private boolean thetaSmoothing = true;
        private boolean roadGuidance = true;
        private double roadWeight = 0.35D;
        private boolean clearanceField = true;
        private int clearanceRadius = 2;
        private double clearanceWeight = 0.5D;
        private boolean estimateThroughUnknown = true;
        private int maxUnknownDistance = 96;
        private double jumpHeight = 0.0D;

        private Builder() {
        }

        public Builder searchRadius(int value) {
            this.searchRadius = clamp(value, 8, 128);
            return this;
        }

        public Builder maxTargetDistance(int value) {
            this.maxTargetDistance = clamp(value, 32, 512);
            return this;
        }

        public Builder maxFall(int value) {
            this.maxFall = clamp(value, 0, 4);
            return this;
        }

        public Builder useJumpBoost(boolean value) {
            this.useJumpBoost = value;
            return this;
        }

        public Builder thetaSmoothing(boolean value) {
            this.thetaSmoothing = value;
            return this;
        }

        public Builder roadGuidance(boolean value) {
            this.roadGuidance = value;
            return this;
        }

        public Builder roadWeight(double value) {
            this.roadWeight = clamp(value, 0.0D, 1.0D);
            return this;
        }

        public Builder clearanceField(boolean value) {
            this.clearanceField = value;
            return this;
        }

        public Builder clearanceRadius(int value) {
            this.clearanceRadius = clamp(value, 1, 4);
            return this;
        }

        public Builder clearanceWeight(double value) {
            this.clearanceWeight = clamp(value, 0.0D, 1.0D);
            return this;
        }

        public Builder estimateThroughUnknown(boolean value) {
            this.estimateThroughUnknown = value;
            return this;
        }

        public Builder maxUnknownDistance(int value) {
            this.maxUnknownDistance = clamp(value, 0, 256);
            return this;
        }

        public Builder jumpHeight(double value) {
            this.jumpHeight = clamp(value, 0.0D, 8.0D);
            return this;
        }

        public PathSettings build() {
            return new PathSettings(
                    this.searchRadius,
                    this.maxTargetDistance,
                    this.maxFall,
                    this.useJumpBoost,
                    this.thetaSmoothing,
                    this.roadGuidance,
                    this.roadWeight,
                    this.clearanceField,
                    this.clearanceRadius,
                    this.clearanceWeight,
                    this.estimateThroughUnknown,
                    this.maxUnknownDistance,
                    this.jumpHeight
            );
        }

        private static int clamp(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }

        private static double clamp(double value, double min, double max) {
            return Math.max(min, Math.min(max, value));
        }
    }
}
