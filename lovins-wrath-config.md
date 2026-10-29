# Lovin 的愤怒 JSON 配置说明

运行游戏后会生成配置文件：
`config/goose/goose-curios/lovins-wrath.json`

服务端每 100 tick（正常速度约 5 秒）检查一次配置文件修改时间。有效修改会自动同步给在线客户端，并刷新已佩戴戒指的属性；删除属性项或更换计算方式也会移除旧加成。配置读取或解析失败时保留上一份有效规则，首次加载失败则不启用成长与属性加成。首次登录也会同步服务端规则，客户端本地配置不会覆盖联机规则。

文件检查是全服共用一次，不按玩家或戒指数量重复执行。戒指自身不再每 tick 检查属性，而是在装备变化、登录/重生、怒意奖励和配置更新时触发刷新；装备变化产生的刷新请求会合并，在下一次服务器 tick 处理。

如果这个文件已经生成过，更新模组不会自动覆盖旧配置；想使用新的默认值，需要手动修改或删除旧配置让它重新生成。配置及序列化后的同步内容限制为 262144 字符，超过限制会拒绝加载并记录日志。

## 游戏内查看

普通介绍只显示三项能力、当前怒意与已完成里程碑数。按住 Shift 展开装备限制、反噬与成长规则；在背包或容器中 Shift + 右键戒指打开猎杀记录。

- 猎杀页：每个目标一行，显示下一档进度与奖励，点击展开全部门槛；支持未完成、已完成筛选及滚动。
- 属性页：仅列出自定义属性及当前戒指加成，悬停查看公式、上限和计算方式。
- 契约页：列出允许的武器、护甲、饰品及标签。当前实现按伤害发生时的主手检查武器；铁魔法另行禁止。

达成里程碑会显示一次短消息。界面只读，不会移动物品或修改进度。返回键或完成按钮返回原容器，物品移走或容器失效时关闭详情。

## 完整示例

```json
{
  "initial_wrath": 0,

  "allowed_curios": [],

  "allowed_weapons": [
    "minecraft:wooden_sword"
  ],

  "allowed_armor": [
    "minecraft:leather_helmet",
    "minecraft:leather_chestplate",
    "minecraft:leather_leggings",
    "minecraft:leather_boots"
  ],

  "growth_targets": [
    { "id": "minecraft:zombie", "kills": 10, "wrath": 1 },
    { "id": "minecraft:skeleton", "kills": 10, "wrath": 1 },
    { "id": "minecraft:slime", "kills": 10, "wrath": 1 },
    { "id": "minecraft:ender_dragon", "kills": 1, "wrath": 25 },
    { "id": "minecraft:wither", "kills": 1, "wrath": 25 },
    { "id": "minecraft:warden", "kills": 1, "wrath": 25 }
  ],

  "attribute_bonus": {
    "custom": [
      {
        "id": "minecraft:generic.armor",
        "label": "护甲",
        "base_percent": 1000.0,
        "per_wrath_percent": 500.0,
        "max_percent": -1,
        "operation": "multiply_base"
      }
    ]
  }
}
```

## 字段说明

`initial_wrath`：初始怒意值。

`allowed_curios`：允许佩戴的饰品白名单。可填写物品 ID，也可填写物品标签，例如 `"#forge:gems"`。

`allowed_weapons`：允许造成伤害的主手武器白名单。默认只允许 `minecraft:wooden_sword`。

`allowed_armor`：允许穿戴的护甲白名单。默认是四件皮甲。可填写物品 ID，也可填写物品标签。

`growth_targets`：一次性猎杀里程碑。每项的 `id` 是实体 ID 或实体标签，`kills` 是累计击杀门槛，`wrath` 是达成时一次性奖励的怒意；两个数必须是正整数。例如 `{ "id": "minecraft:zombie", "kills": 10, "wrath": 5 }` 表示第 10 次击杀僵尸时获得 5 怒意，第 11 次及以后不再重复奖励。

同一个目标可以配置多档，例如再加 `{ "id": "minecraft:zombie", "kills": 50, "wrath": 10 }`，第 50 次会额外获得 10 怒意，总奖励为 15。相同目标和门槛的重复项只保留第一项。标签示例：`{ "id": "#minecraft:skeletons", "kills": 20, "wrath": 3 }`，标签内实体共享该目标的计数；一次击杀同时匹配实体 ID 和标签时，两者分别推进、分别领奖。

只有佩戴戒指时归属于玩家的击杀才会计入。各目标的计数、已领取门槛与怒意保存在戒指 NBT 中，卸下、重进世界后保留，换另一枚戒指则使用另一份进度。猎杀记录显示每档进度和领取状态。目标计数到最高门槛后停止增长；以后提高最高门槛时从保存的计数继续。

本次击杀匹配的所有里程碑都已完成时，不再改写戒指数据，也不增加旧的总击杀计数。总击杀字段保留升级前的数值，之后仅统计能推进至少一个目标的击杀。多个目标同时推进时总击杀仍只加 1，旧已领奖励不会重新发放。

没有匹配 `growth_targets` 中任何实体 ID 或标签的击杀，不计入总击杀、不推进里程碑，也不提供怒意。`growth_targets` 缺省或为空时，没有任何击杀成长。

旧的字符串写法仍可读取：`"minecraft:zombie"` 转为击杀 1 次奖励 1 怒意，`"minecraft:wither=25"` 转为击杀 1 次奖励 25 怒意，均只奖励一次。升级不会清空旧戒指已有怒意和总击杀数，但旧版本没有按目标统计，新的里程碑计数从零开始。修改奖励不会使已领门槛再次发奖；修改门槛则视为新的一档。无效配置项会被跳过并写入日志。

`attribute_bonus.custom`：唯一的属性加成列表，只给其中明确配置的属性 ID 加成。支持原版和模组属性；未列出的属性不生效。列表为空、缺省、为 `null`，或整个 `attribute_bonus` 缺省、为 `null` 时，不提供任何属性加成。首次生成的默认文件明确列出护甲、盔甲韧性、最大生命值、击退抗性四项。

已移除全属性模式及黑名单，不再需要 `mode`、`blacklist` 和 `attribute_bonus` 顶层的通用数值字段。旧配置中的这些字段会被忽略，只读取 `custom`。每项需要 `id`；`label` 可以不填，不填时使用属性自身的翻译名。无效或未注册的属性 ID 会被跳过。只有玩家自身拥有的属性能生效；百分比乘法不会让基础值为零的属性凭空增加，也不能突破属性自身的取值上限。

以下字段分别配置在每个 `custom` 属性项中：

`base_percent`：基础百分比。默认 `1000.0`，也就是 1000%。

`per_wrath_percent`：每点怒意增加的百分比。默认 `500.0`，也就是每点怒意增加 500%。

`max_percent`：最高百分比。填 `-1` 表示无上限。非负上限始终生效，即使它低于 `base_percent`。

`operation`：属性计算方式。可写 `multiply_base` 或 `multiply_total`，通常推荐 `multiply_base`。
