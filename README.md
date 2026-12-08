# Goose Curios

Goose Curios 是一个面向 Minecraft 1.20.1 Forge 的 Curios 饰品模组，围绕 TACZ、Goety（诡厄巫法）、SlashBlade Resharped（拔刀剑重铸）与 Iron's Spells 'n Spellbooks（铁之咒语）构建高机制深度的战斗饰品。

## 饰品

### 承载着邦德的意志

与 TACZ 联动的饰品。脱战后持枪瞄准进入隐匿表现并持续累积伤害加成，满蓄力时触发范围时停；支持在背包或 Curios 槽位中按住 Shift 并右键打开设置界面。

### 九魔·九厄

与 Goety 联动的饰品。佩戴后围绕诡厄巫法魔杖构建多杖齐射与派系共鸣，快捷栏内不同魔杖可提供伤害加成与同步齐射收益。

### 赛博精神病

与 TACZ 联动的饰品。将爆头收益调整为受幸运值影响的累积概率触发机制，未爆头时逐步提高后续爆头概率。

### 罪业怒火

强约束成长型饰品。佩戴后强制解除非白名单护甲与其他饰品，并通过击杀配置的 Boss/目标里程碑持续累积怒火与属性加成；支持 Shift 右键查看击杀进度界面。

### 寸鞘·明镜见切

与拔刀剑重铸联动的格挡反击饰品。持刀右键进入见切架势，按时机触发完美/精准弹反、蓄势增伤、定身破防与 SA 反击加速，并支持 Shift 右键设置界面。

### 焚书者的舌钉

与铁之咒语联动的近战瞬发施法饰品。允许消耗生命值瞬发法术与赊借冷却，并在限定射程内强化法术输出。

### 倦怠剧场的千面戏谱

跨流派连招与演出评分饰品。鼓励玩家在多流派（拔刀剑、枪械、铁之咒语、诡厄巫法、原版近战/远程）之间交替出招提升演出评价、触发瞬切无前摇与终幕爆发，支持 Shift 右键设置界面。

> 模组内另保留两件开发中的占位饰品（葬仪师的提灯、枪巫的机匣），目前未实装玩法逻辑且不计入收藏家进度。

## 依赖

- Minecraft 1.20.1
- Forge 47.3.0+
- Curios API 5.x
- Goety 2.5.0+
- TACZ 1.1.4+
- 可选联动：Iron's Spells 'n Spellbooks 3.x、SlashBlade Resharped、Malum、Champions、Elemental Combat、A Belated Gift、Rough Blade、Oculus

## 配置

配置文件位于 `.minecraft/config/goose/goose-curios/`。客户端表现、饰品数值与联动行为可按配置项调整。

## 构建

```bash
git clone https://github.com/LuckBigGoose/goose-curios.git
cd goose-curios
./gradlew build
```

Windows 可使用：

```powershell
.\gradlew.bat build
```

构建前请确认 `libs/` 目录包含 `build.gradle` 所引用的本地依赖 JAR（如 Goety、TACZ、Iron's Spells、SlashBlade Resharped 等）。

## 反馈与贡献

欢迎通过 Issue 反馈问题、兼容性异常或平衡性建议。提交 Pull Request 时，请说明修改范围、测试环境和验证结果。

## 许可证

本项目基于 MIT License 开源。
