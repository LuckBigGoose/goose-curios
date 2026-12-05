package com.luckgoose.goosecurios.client;

/**
 * 寸鞘·明镜见切客户端右键输入缓冲与轻点弹反锁存状态机（纯 Java，零 MC 静态依赖）：
 * <ul>
 *   <li><b>防吞键缓冲（{@value #GUARD_BUFFER_TICKS} tick / 0.30s）</b>：在空架冷却或破防失衡即将结束前新按下的右键会被缓冲，并在恢复瞬间自动无缝举刀</li>
 *   <li><b>轻点弹反锁存（Tap-Parry Latch）</b>：极短轻点右键（{@code < perfectWindowTicks}）时自动锁存至完整完美格挡窗口结束，避免松手过快提前截断完美帧</li>
 *   <li><b>防误吞反击窗</b>：格挡成功进入 {@code COUNTER_READY} 或破防进入 {@code VULNERABLE} 时清空旧缓冲但不伪造新按下边沿，持续按住旧右键绝不误吞 3 秒反击窗口</li>
 * </ul>
 */
public final class IaijutsuClientInputBuffer {

    public static final int GUARD_BUFFER_TICKS = 6;
    private static final int RELEASED_TAP_BUFFER_CAP_TICKS = 3;

    public enum Action {
        NONE,
        START_GUARD,
        STOP_GUARD
    }

    private boolean wasUseKeyDown;
    private boolean tapParryLatched;
    private int guardBufferTicks;

    public void reset() {
        wasUseKeyDown = false;
        tapParryLatched = false;
        guardBufferTicks = 0;
    }

    /**
     * 达成完美/精准格挡、破防失衡或触发左键反击时调用：
     * 清空缓冲与轻点锁存，同时保留物理按键状态，防止玩家尚未松开的旧右键立即误触发下一次架刀。
     */
    public void onParryOrInterrupt() {
        tapParryLatched = false;
        guardBufferTicks = 0;
    }

    public boolean isUseKeyTrackedDown() {
        return wasUseKeyDown;
    }

    public boolean isTapParryLatched() {
        return tapParryLatched;
    }

    public int guardBufferTicks() {
        return guardBufferTicks;
    }

    public Action step(boolean useDown,
                       boolean canHoldBlade,
                       boolean vulnerable,
                       boolean isCurrentlyGuarding,
                       int guardElapsedTicks,
                       int perfectWindowTicks,
                       boolean cooldownReady) {
        int minLatchTicks = Math.max(1, perfectWindowTicks);

        // 1. 检测物理右键按下 / 松开边沿
        if (useDown && !wasUseKeyDown) {
            wasUseKeyDown = true;
            if (isCurrentlyGuarding && tapParryLatched) {
                // 轻点锁存期间再次按住右键：无缝衔接为持续长按架刀
                tapParryLatched = false;
                guardBufferTicks = 0;
                return Action.NONE;
            }
            if (canHoldBlade) {
                guardBufferTicks = GUARD_BUFFER_TICKS;
            }
        } else if (!useDown && wasUseKeyDown) {
            wasUseKeyDown = false;
            if (isCurrentlyGuarding) {
                if (canHoldBlade && !vulnerable && guardElapsedTicks < minLatchTicks) {
                    // 轻点右键：锁存至完整完美窗口结束，确保短点也能完整覆盖 0.25s 完美帧
                    tapParryLatched = true;
                    return Action.NONE;
                }
                tapParryLatched = false;
                guardBufferTicks = 0;
                return Action.STOP_GUARD;
            }
            // 未举刀时松手：若是在冷却末尾轻点预输入，保留短窗口缓冲使其在冷却归零瞬间自动完成轻点弹反
            guardBufferTicks = Math.min(guardBufferTicks, RELEASED_TAP_BUFFER_CAP_TICKS);
        }

        // 2. 处理轻点弹反锁存期
        if (tapParryLatched) {
            if (!isCurrentlyGuarding) {
                tapParryLatched = false;
            } else if (!canHoldBlade || vulnerable || guardElapsedTicks >= minLatchTicks) {
                tapParryLatched = false;
                return Action.STOP_GUARD;
            } else {
                return Action.NONE;
            }
        }

        // 3. 消费右键预输入缓冲（涵盖正常零延迟起手 + 冷却/失衡恢复瞬间无缝起手）
        if (guardBufferTicks > 0) {
            if (!canHoldBlade) {
                guardBufferTicks = 0;
                return Action.NONE;
            }
            if (isCurrentlyGuarding) {
                guardBufferTicks = 0;
                return Action.NONE;
            }
            if (!vulnerable && cooldownReady) {
                guardBufferTicks = 0;
                tapParryLatched = !useDown;
                return Action.START_GUARD;
            }
            guardBufferTicks--;
        }

        return Action.NONE;
    }
}
