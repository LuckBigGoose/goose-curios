# 项目审查修复记录

日期：2026-10-29。基于当前工作区版本修复，保留原有未提交功能。

## 修复内容

1. **时停与存档**：冻结只取消世界中的实体 tick 并锁定姿态，不再修改会持久化的 `NoAI`、`NoGravity`。服务端和客户端均覆盖普通实体及乘客 tick；实体离开世界时清理快照和恢复运行时速度。
2. **装备计数**：装备变化事件和物品回调只提出刷新请求，同一玩家的请求合并，在玩家 tick 结束时重新统计实际槽位。这样也覆盖 Curios 缩减槽位时先调用卸装回调、后清空物品的情况。登录、维度切换和重生重新统计，退出清理。
3. **重叠时停**：移除实例后检查剩余实例的覆盖范围，仍受影响的实体保留原快照；最后一个实例结束时恢复。
4. **设置目标**：数据包包含容器 ID 和具体槽位，服务端只修改当前有效容器的对应饰品，不再按背包顺序寻找第一枚。
5. **快速设置更新**：五个开关编码为一个字节，每次点击只发一次包；固定大小、单槽处理取消原先会丢失最后一次操作的 200ms 丢包限流。界面保留最新编辑值，服务端按接收顺序应用。
6. **新追踪者同步**：在 `PlayerEvent.StartTracking` 补发当前冻结状态。客户端允许冻结包先于实体生成包短暂等待，在实体到达后捕获完整动画快照；离开世界、实体移除时清理。
7. **九魔·九厄同步版本**：加成过期只清除效果内容，保留同步版本，后续施法继续递增。隐藏 HUD 时保留的旧版本不会阻止新效果更新。
8. **无效扫描**：没有时停实例的玩家调用移除方法时立即返回，不遍历全服冻结实体。

设置包格式已改变，网络协议从 **3 升为 4**，客户端和服务端必须一起更新。

## 参考实现

直接检查了 GitHub 上的 Curios 和 Forge 源码，并与本地实际依赖版本的源码对照。参考的是事件时序和同步入口，未复制第三方实现。

- Curios `CuriosEventHandler`：先发布 `CurioChangeEvent`，再调用物品卸装/装备回调；`playerStartTracking` 向新追踪者发送当前饰品状态。
  - 仓库提交：`a91da6ba2396f6ed9042c8a47a471ca5efc97da8`（本次查询的 1.20.x 分支）。
  - https://github.com/TheIllusiveC4/Curios/blob/a91da6ba2396f6ed9042c8a47a471ca5efc97da8/src/main/java/top/theillusivec4/curios/common/event/CuriosEventHandler.java
  - 本地核对：Curios 5.14.1+1.20.1 的 `CuriosEventHandler`、`CurioStacksHandler`。
- Forge `PlayerEvent.StartTracking`：玩家开始接收目标实体更新时触发。
  - https://github.com/MinecraftForge/MinecraftForge/blob/1.20.x/src/main/java/net/minecraftforge/event/entity/player/PlayerEvent.java
- 本地 Minecraft 1.20.1 / Forge 47.3.0 源码：检查 `ServerLevel` 和 `ClientLevel` 的实体/乘客 tick 入口，以及 `Mob`、`Entity` 对 AI、重力开关的保存行为。

## 验证与边界

最终 `gradlew.bat build --offline` 通过，**40 项测试通过，0 失败、0 错误、0 跳过**。产物为 `build/libs/goose-curios-1.0.9.jar`。核对了客户端和服务端普通实体/乘客 tick 的四个 Mixin 映射均已生成，新客户端 Mixin 已进入最终 jar。`git diff --check` 通过。

新增 9 项 JUnit 回归测试，覆盖持久化开关不被改写、卸载清理、重叠时停交接、无实例提前返回、死亡实体继续 tick、装备回调合并、指定容器槽位、连续点击最终状态、设置包编解码及效果过期后的版本衔接。其中若干场景在一项测试中组合验证。

没有自动修复旧版本已经写入存档的 `NoAI` / `NoGravity`：旧数据没有记录标记，无法区分原本关闭 AI 的实体与异常遗留状态。

单元测试使用模拟世界和玩家；不能替代多人联机、各容器 GUI 和其他模组组合下的实机验证。未进行大型服务器压力测试。
