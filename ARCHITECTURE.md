# 从一辆矿车读懂 PepperMinecart

`CartType` 是封闭的内置行为集合（`sealed interface`），描述方块放到矿车上之后如何交互、取下和摧毁。`CartData` 负责把类型 ID 与方块物品序列化到矿车的 `PersistentDataContainer`。`CartManager` 编排矿车的完整生命周期，对外只通过 `CartListener` 接收 Bukkit 事件。

两条核心产品规则把整套设计保持在极简状态：
1. **取下必须背包有空位**（空槽或可堆叠槽位）：不走地上溢出掉落，天然不存在 `ItemSpawnEvent` 重入与半交付回滚。
2. **任何带库存的矿车必须先清空才能取下**（木桶、发射器、陷阱箱、箱子矿车、漏斗矿车一律如此，仅潜影盒按原版例外）：永不产生带库存 NBT 的非潜影盒方块物品。

## 跟踪一次「放上 → 使用 → 取下」

以玩家把一个木桶放到普通矿车上为例：

1. **事件入口**　[CartListener](src/main/java/ltd/pepper/pepperminecart/cart/CartListener.java) 校验主手与 `pepperminecart.use` 权限，转交给 [CartManager.interact](src/main/java/ltd/pepper/pepperminecart/cart/CartManager.java)。同一辆矿车的同步重入点击由 `interacting` 集合拦下。
2. **放上方块**　`CartManager.place` 校验方块白/黑名单与空车状态，经 [BukkitEventProtection](src/main/java/ltd/pepper/pepperminecart/protection/BukkitEventProtection.java) 发出 `CartBlockPlaceEvent` 和模拟 `BlockPlaceEvent`。保护回调结束后再次核对位置、空车与主手快照，再扣减冷却与物品、写 PDC、设展示方块并调用 `CartType.onPlaced`。若 `onPlaced` 抛异常，回滚矿车状态并退还物品。
3. **使用界面**　玩家非潜行右键时，[ContainerCart.onUse](src/main/java/ltd/pepper/pepperminecart/type/ContainerCart.java) 从方块物品载入共享库存，交给 [CartMenus](src/main/java/ltd/pepper/pepperminecart/cart/CartMenus.java) 打开并登记。`CartMenus.tick()` 每 tick 检查矿车有效性、类型一致性与 8 格距离，越界或矿车消失时自动关闭并触发写回回调。
4. **取下方块**　玩家潜行右键时，`CartManager.takeOff` 依次执行 `canTakeOff`（非潜影盒容器与原版箱子/漏斗矿车须先清空）、无乘客校验、[ItemDelivery.canFit](src/main/java/ltd/pepper/pepperminecart/cart/ItemDelivery.java) 背包空间校验、`BukkitEventProtection.denyTakeOff`、冷却校验、关闭所有正在查看的界面并二次复核状态与背包空间；随后调用 `CartType.takeOff`、直接入包并清除 PDC 与展示方块。
5. **矿车摧毁**　`EntityRemoveEvent` 触发 `CartManager.onRemoved`：先关闭全部界面完成写回，忽略 `UNLOAD` / `PLAYER_QUIT`，再调用 `CartType.onDestroyed`。非潜影盒容器逐件掉落内容物与清空后的容器方块；潜影盒原样携带内容物。

## 从哪里开始改

| 开发任务 | 先读这里 | 需要守住的规则 |
| --- | --- | --- |
| 调整交互、保护或重入逻辑 | [CartManager](src/main/java/ltd/pepper/pepperminecart/cart/CartManager.java) 和 [BukkitEventProtection](src/main/java/ltd/pepper/pepperminecart/protection/BukkitEventProtection.java) | 保护事件与关界面回调之后必须重校验目标状态与背包空间；取下只走入包，不触发地上掉落 |
| 调整原版矿车双向转换 | [VanillaMinecartCart](src/main/java/ltd/pepper/pepperminecart/type/VanillaMinecartCart.java) 和 [MinecartReplacer](src/main/java/ltd/pepper/pepperminecart/cart/MinecartReplacer.java) | 换实体前先复制属性与 PDC，失败时迁回乘客并清理新实体；箱子/漏斗矿车非空时拒绝取下 |
| 调整容器、发射器或铁砧行为 | [ContainerCart](src/main/java/ltd/pepper/pepperminecart/type/ContainerCart.java)、[DispenserCart](src/main/java/ltd/pepper/pepperminecart/type/DispenserCart.java)、[AnvilCart](src/main/java/ltd/pepper/pepperminecart/type/AnvilCart.java) | 非潜影盒容器无论取下还是摧毁都不得产出带库存 NBT 的方块物品；发射器弹射前先扣库存并落盘再 `dropItem` |
| 调整界面生命周期与关闭顺序 | [CartMenus](src/main/java/ltd/pepper/pepperminecart/cart/CartMenus.java) | `LOWEST` 标记 `closing`、`MONITOR` 清理并触发写回，防止其他插件在 `InventoryCloseEvent` 里移除矿车引发二次关闭 |
| 新增或修改配置项 | [PluginConfig](src/main/java/ltd/pepper/pepperminecart/config/PluginConfig.java) 和 `src/main/resources/config.yml` | 声明在 `PluginConfig.Model`（PepperLib `@ConfigModel`），数值统一加 `@ConfigRange(clamp = true)`，非法值回落默认值 |

## 状态所有权与不变量

- **持久化状态**全部收敛在矿车实体的 `PersistentDataContainer`（[CartData](src/main/java/ltd/pepper/pepperminecart/cart/CartData.java)）：`pepperminecart:cart-type` 与 `pepperminecart:item`，不维护离线实体表；旧存档里的未知类型 ID 兜底为 [PlainBlockCart](src/main/java/ltd/pepper/pepperminecart/type/PlainBlockCart.java)。
- **运行期状态**严格限定在三个小表内：`CartManager.interacting` 同步重入集合、`CartMenus.openMenus` 打开界面登记表、`ContainerCart` / `AnvilCart` 活跃会话表（均由 `CartMenus` 的关闭回调驱动清理）。
- **高频热路径**：`CartMenus.tick()` 在无打开界面时 O(1) 零分配早退；`CartManager.onMove()` 仅对声明 `handlesMove() == true` 的类型（`DispenserCart`、`NoteBlockCart`、`BellCart`、`CampfireCart`）构造 `ManagedCartImpl`，其余矿车零分配早退。
