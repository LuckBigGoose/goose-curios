package com.luckgoose.goosecurios.client;

/**
 * 右下角多饰品 HUD 纵向避让布局协调器。
 */
public final class BottomRightHudLayout {

    private static final int MAX_SLOTS = 8;
    private static final int VERTICAL_GAP_PX = 4;

    private static final int[] CLAIMED_TOP = new int[MAX_SLOTS];
    private static final int[] CLAIMED_BOTTOM = new int[MAX_SLOTS];
    private static int claimedCount;

    private BottomRightHudLayout() {
    }

    public static void beginFrame() {
        claimedCount = 0;
    }

    /**
     * 为即将绘制的右下角 HUD 分配无碰撞的顶部纵坐标（重叠时向上顺延）。
     *
     * @param preferredTopY 期望起始 Y 坐标
     * @param contentHeight 该 HUD 占用的总像素高度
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
            int bottom = y + safeH + 1;
            for (int i = 0; i < claimedCount; i++) {
                if (top < CLAIMED_BOTTOM[i] && bottom > CLAIMED_TOP[i]) {
                    y = CLAIMED_TOP[i] - VERTICAL_GAP_PX - safeH;
                    moved = true;
                    break;
                }
            }
        }

        if (y < 6) {
            y = 6;
        }

        if (claimedCount < MAX_SLOTS) {
            CLAIMED_TOP[claimedCount] = y - 1;
            CLAIMED_BOTTOM[claimedCount] = y + safeH + 1;
            claimedCount++;
        }
        return y;
    }
}
