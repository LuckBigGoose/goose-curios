package com.luckgoose.goosecurios.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottomRightHudLayoutTest {

    @Test
    void singleHudKeepsPreferredPosition() {
        BottomRightHudLayout.beginFrame();
        int y = BottomRightHudLayout.allocate(200, 26);
        assertEquals(200, y);
    }

    @Test
    void overlappingBottomRightHudsStackUpwardWithoutCollision() {
        BottomRightHudLayout.beginFrame();
        // 模拟底部 HUD（48px 高）先占位在 height - 48 上方
        int firstHudY = BottomRightHudLayout.allocate(152, 48);
        assertEquals(152, firstHudY);

        // 千面戏谱（26px 高）请求同一基准区，应自动向上避让
        int playbookY = BottomRightHudLayout.allocate(174, 26);
        assertTrue(playbookY + 26 + 4 <= firstHudY,
                "Playbook HUD should stack cleanly above an existing bottom-right HUD without overlap");
    }

    @Test
    void frameResetClearsPreviousClaims() {
        BottomRightHudLayout.beginFrame();
        BottomRightHudLayout.allocate(152, 48);

        BottomRightHudLayout.beginFrame();
        int playbookY = BottomRightHudLayout.allocate(174, 26);
        assertEquals(174, playbookY);
    }
}
