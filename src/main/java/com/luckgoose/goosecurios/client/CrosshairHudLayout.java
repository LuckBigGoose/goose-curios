package com.luckgoose.goosecurios.client;

/**
 * 准星下方多饰品 HUD 纵向区间动态让位协调器（零堆内存分配，每渲染帧重置）。
 * <p>
 * 当玩家仅激活单个饰品 HUD 时，保持其原始默认纵坐标不变；
 * 当同时激活多个准星下 HUD（如居合铁则 / 焚书者舌钉 / 枪巫机匣 / 千面戏谱 / 葬仪师提灯）时，
 * 自动按实际渲染高度向下顺延避让，避免条块与数值重叠。
 */
public final class CrosshairHudLayout {

    private static final int MAX_SLOTS = 8;
    private static final int VERTICAL_GAP_PX = 4;

    private static final int[] CLAIMED_TOP = new int[MAX_SLOTS];
    private static final int[] CLAIMED_BOTTOM = new int[MAX_SLOTS];
    private static int claimedCount;

    private CrosshairHudLayout() {
    }

    public static void beginFrame() {
        claimedCount = 0;
    }

    /**
     * 为即将绘制的准星 HUD 分配无碰撞的顶部纵坐标。
     *
     * @param preferredTopY 期望起始 Y 坐标（例如 {@code height / 2 + 16}）
     * @param contentHeight 该 HUD 从起始 Y 向下占用的总像素高度（含底部缩放文字）
     * @return 避让已绘制 HUD 后的实际起始 Y 坐标
     */
    public static int allocate(int preferredTopY, int contentHeight) {
        int safeH = Math.max(4, contentHeight);
        int y = preferredTopY;

        boolean moved = true;
        int guard = 0;
        while (moved && guard++ < MAX_SLOTS + 2) {
            moved = false;
            int top = y - 1;
            int bottom = y + safeH;
            for (int i = 0; i < claimedCount; i++) {
                if (top < CLAIMED_BOTTOM[i] && bottom > CLAIMED_TOP[i]) {
                    y = CLAIMED_BOTTOM[i] + VERTICAL_GAP_PX;
                    moved = true;
                    break;
                }
            }
        }

        if (claimedCount < MAX_SLOTS) {
            CLAIMED_TOP[claimedCount] = y - 1;
            CLAIMED_BOTTOM[claimedCount] = y + safeH;
            claimedCount++;
        }
        return y;
    }
}
