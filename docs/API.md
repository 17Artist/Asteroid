# Asteroid API 文档

## 初始化

```java
import priv.seventeen.artist.asteroid.internal.NMSLoader;

public class MyPlugin extends JavaPlugin {
    @Override
    public void onEnable() {
        NMSLoader.load(this); // 自动检测版本，加载 NMS 实现，注册数据包监听事件
    }
}
```

所有 API 通过 `AsteroidAPI` 静态方法访问。

---

## 自定义实体

基于 LivingEntity 的自定义实体，通过 Ability 组合模式按需加载功能。

### 创建

```java
// 绑定 owner（实体可跟随 owner）
CustomEntity entity = AsteroidAPI.createCustomEntity(player, 2.0, 1.5);

// 在指定位置创建
CustomEntity entity = AsteroidAPI.createCustomEntity(location, 2.0, 1.5);
```

### 能力

```java
// 碰撞箱 + 偏移
HitboxAbility hitbox = new HitboxAbility(2.0, 1.5);
hitbox.setOffset(0, 1.0, 2.0);
entity.addAbility(hitbox);

// 伤害回调（返回 true 取消伤害）
entity.addAbility(new DamageAbility((attacker, damage) -> false));

// 交互回调
entity.addAbility(new InteractAbility((interactor, mainHand) -> {
    interactor.sendMessage("右键交互");
}));

// 移除回调
entity.addAbility(new RemoveAbility(() -> {}));

// 跟随 owner
entity.addAbility(new FollowOwnerAbility());

// 自定义 tick
entity.addAbility(new CustomTickAbility(e -> {
    e.getBukkitEntity().getWorld().spawnParticle(Particle.FLAME, e.getLocation(), 1);
}));

// 查询 / 移除
entity.hasAbility(HitboxAbility.class);
entity.removeAbility(HitboxAbility.class);
entity.getAbilities(); // 所有已挂载的能力
```

### 坐骑

5 种模式：`GROUND`（地面）、`FLY`（飞行）、`BOAT`（船）、`CAR`（汽车）、`DIVING`（潜艇）。

```java
CustomEntity mount = AsteroidAPI.createCustomEntity(player, 1.5, 1.0);

// 飞行坐骑
mount.addAbility(new MountAbility(MountAbility.MountType.FLY, 0.5F));

// 多座位
SeatAbility seats = new SeatAbility();
mount.addAbility(seats);
seats.addSeat(0, 0, 0);        // 驾驶位
seats.addSeat(0.8, 0, -0.5);   // 右后
seats.addSeat(-0.8, 0, -0.5);  // 左后
seats.addPassenger(mount, player);

// 船（惯性系统，A/D 转向，水中浮力）
mount.addAbility(new MountAbility(MountAbility.MountType.BOAT, 0.4F, 0.08F, 0.06F, 3.5F));

// 潜艇（空格上浮，Shift 下潜）
mount.addAbility(new MountAbility(MountAbility.MountType.DIVING, 0.3F));
```

### 移除

```java
entity.remove(); // 触发 RemoveAbility 回调，清理座位
```

---

## 静态碰撞体

普通自定义实体的尺寸用于命中判定。需要能挡住移动、承托落体的服务端碰撞体时，使用独立的 `StaticCollider`。坐标是世界坐标，单位为格，X、Y、Z 的范围彼此独立。

```java
import org.bukkit.util.BoundingBox;
import priv.seventeen.artist.asteroid.AsteroidAPI;
import priv.seventeen.artist.asteroid.entity.StaticCollider;

// 在所属世界的执行线程中创建，原点所在区块需要已加载。
if (!AsteroidAPI.supportsStaticColliders()) return;
BoundingBox box = new BoundingBox(7.465, 96.135, 8.3175, 9.285, 96.84, 9.0575);
StaticCollider collider = AsteroidAPI.createStaticCollider(world, box);
int id = collider.getEntityId();
BoundingBox actual = collider.getBounds(); // 实际边界的副本

// 保存句柄，在移除时调用。重复调用是安全的。
collider.remove();
```

- 一次创建一个固定、轴对齐的长方体，原点在底面中心。不自动分段；大盒应在 X、Y、Z 的 16 格区段边界拆开，否则远端可能不参与碰撞检测。
- 各边必须有限且大于零。无效尺寸抛出 `IllegalArgumentException`，原点区块未加载或生成被拒绝时抛出 `IllegalStateException`。不强制加载区块。
- `getUniqueId()` 和 `getBukkitEntity()` 可用于关联实体，不要传送或缩放代理。实体不写入世界存档，由调用方负责卸载时清理、加载时重建。
- 该 API 只负责服务端物理。原版客户端不会自动获得自定义碰撞盒，调用方仍需同步边界并在客户端处理移动预测。
- 使用 Blink 共享宿主时，依赖只用于编译，运行时复用宿主。早于本接口的宿主连 `supportsStaticColliders()` 都没有；若需兼容，请先确认方法存在，再加载调用新接口的代码。

---

## 属性桥接

跨版本统一的原版 AttributeModifier 操作。1.20.4 及以下使用 UUID 标识，1.21+ 使用 ResourceLocation 标识，API 层完全透明。

```java
AttributeBridge bridge = AsteroidAPI.getAttributeBridge();

// 属性 ID：1.20.4 及以下用 "minecraft:generic.max_health"，1.21+ 用 "minecraft:max_health"
// 可通过 getAvailableAttributes() 获取当前版本的完整列表

// 设置修改器（operation: 0=加法, 1=基础乘法, 2=最终乘法）
bridge.setModifier(entity, "minecraft:max_health", "myplugin:bonus_hp", 10.0, 0);

// 查询
bridge.getBaseValue(entity, "minecraft:max_health");   // 基础值
bridge.getFinalValue(entity, "minecraft:max_health");   // 最终值（含修改器）
bridge.hasAttribute(entity, "minecraft:max_health");    // 是否拥有该属性

// 移除
bridge.removeModifier(entity, "minecraft:max_health", "myplugin:bonus_hp");
bridge.removeAllModifiers(entity, "myplugin:");  // 按前缀批量移除

// 获取当前版本所有可用属性
List<String> attrs = bridge.getAvailableAttributes();
```

---

## 数据包

### 监听

```java
AsteroidAPI.addPacketListener(plugin, new PacketListener() {
    @Override
    public void onReceive(PacketEvent event) {
        // 语义化判断 + 读取
        if (event.is(PacketType.Play.Client.INTERACT)) {
            int entityId = event.read("entityId", int.class);
        }

        // 按类型索引读取（不依赖 PacketType 注册）
        if (event.getPacketName().contains("MovePlayer")) {
            double x = event.fields().readDouble(0);
        }
    }

    @Override
    public void onSend(PacketEvent event) {
        if (event.is(PacketType.Play.Server.ENTITY_DESTROY)) {
            event.setCancelled(true);
        }
    }
});

// 移除监听
AsteroidAPI.removePacketListener(plugin, listener);
```

### 构造与发送

```java
// 工厂方法
Packets.sendEntityDestroy(player, 12345);
Packets.sendEntityVelocity(player, entityId, 0, 8000, 0);
Packets.sendEntityHeadRotation(player, entityId, 90F);
Packets.sendSetPassengers(player, vehicleId, passengerId1, passengerId2);
Packets.sendSetCamera(player, entityId);

// 语义化构造（适用于跨版本字段稳定的包）
Object packet = PacketBuilder.create(PacketType.Play.Server.ENTITY_HEAD_ROTATION)
    .writeSemantic("entityId", entityId)
    .writeSemantic("headYaw", (byte) 64)
    .getPacket();
AsteroidAPI.getPacketHandler().sendPacket(player, packet);

// 注意：实体速度包在 1.20.5+ / 26.x 已将 x/y/z 合并为单个 Vec3 字段，
// 不能再用 writeSemantic("velocityX") 逐分量写入。请直接用工厂方法（已自动适配新旧两种结构）：
Packets.sendEntityVelocity(player, entityId, 0, 8000, 0);

// 底层字段读写
PacketFields fields = PacketFields.of(nmsPacket);
int id = fields.readInt(0);
fields.writeInt(0, newId);
```

### 查询已发送给玩家的区块（2.4.0 起）

在玩家所属线程调用。用区块坐标查询；如果手里是方块坐标，先对 X、Z 分别做 `>> 4`。

```java
if (!AsteroidAPI.supportsSentChunks()) return;
var chunks = AsteroidAPI.getSentChunks(player);
if (chunks == null) return; // 连接尚未就绪或正在切换世界，稍后再查
boolean sent = chunks.contains(chunkX, chunkZ);
chunks.forEachKey(key -> {
    int x = (int) key;
    int z = (int) (key >>> 32);
    // 使用 x 和 z
});
```

快照只记录当前连接、当前维度已经成功写出且尚未卸载的区块，不代表客户端已经渲染完毕。返回空快照表示当前没有已发送的区块，和 `null` 不同。

快照只读。区块集合不变时可以用引用相等跳过重复计算；模型等业务数据发生变化时仍需自行刷新。切换世界或重新登录后请重新获取快照。

跟踪从通道注入时开始。
### 手动注入

```java
AsteroidAPI.getPacketHandler().inject(player);
AsteroidAPI.getPacketHandler().uninject(player);
```

---

## ItemTag

跨版本统一的 NBT / DataComponent 读写。1.20.4 及以下走 NBTTagCompound，1.20.5+ 走 DataComponent (custom_data)，API 完全透明。

```java
// 读取
ItemTag tag = ItemTag.fromItemStack(item);

// 基本类型
tag.putString("id", "my_sword");
tag.putInt("level", 5);
tag.putBoolean("enchanted", true);
tag.putDouble("damage", 15.5);

// 深度路径（自动创建中间节点）
tag.putDeep("stats.attack", ItemTagData.of(15.5));
tag.putDeep("stats.defense", ItemTagData.of(8));

// 保存回物品（返回新 ItemStack）
item = tag.saveTo(item);

// 读取
String id = tag.getString("id");
int level = tag.getInt("level");
double attack = tag.getDeep("stats.attack").asDouble();

// 删除
tag.removeDeep("stats.attack");

// 自动类型推断
tag.putAny("key", anyObject);
tag.putDeepAny("path.to.key", anyObject);

// 深拷贝
ItemTag copy = tag.deepClone();
```

---

## 实体 NMS 操作

```java
IEntityNMS nms = AsteroidAPI.getEntityNMS();

nms.setSize(entity, 2.0F, 3.0F);           // 修改碰撞箱
nms.setPosition(entity, x, y, z);           // 设置位置（不触发 Bukkit 事件）
nms.setRotation(entity, yaw, pitch);        // 设置朝向
nms.isMoveKeyDown(player);                  // 检测玩家是否按下移动键

// 遍历能看到该实体的所有玩家
nms.doWithSeenBy(entity, player -> {
    // 发送自定义数据包等
});
```

---

## 生物 AI

```java
IMobAI ai = AsteroidAPI.getMobAI();

ai.clearGoals(mob);                         // 清除所有 AI Goal
ai.clearTargetGoals(mob);                   // 清除所有 Target Goal
ai.addGoal(mob, 1, nmsGoal);               // 添加自定义 Goal（NMS 对象）
ai.addTargetGoal(mob, 1, nmsGoal);
ai.removeGoal(mob, goalClass);              // 按类型移除
ai.removeTargetGoal(mob, goalClass);

Object nmsEntity = ai.getNMSEntity(mob);    // 获取 NMS 实体
Object goalSelector = ai.getGoalSelector(mob);
Object targetSelector = ai.getTargetSelector(mob);
```

---

## 物品序列化

```java
IItemStackNMS itemNms = AsteroidAPI.getItemStackNMS();

String json = itemNms.item2Json(itemStack);     // 物品 → JSON（SNBT 格式）
ItemStack item = itemNms.json2Item(json);        // JSON → 物品
```

---

## 头颅纹理

通过 URL 或 Base64 设置 / 读取头颅皮肤纹理，跨版本统一（自动处理 GameProfile / ResolvableProfile 等底层差异）。

```java
ISkullNMS skull = AsteroidAPI.getSkullNMS();

SkullMeta meta = (SkullMeta) item.getItemMeta();
// URL 或 Base64 自动识别
skull.setTexture(meta, "http://textures.minecraft.net/texture/<hash>");
// skull.setTexture(meta, "eyJ0ZXh0dXJlcyI6ey...");  // 或 Base64
item.setItemMeta(meta);

String url = skull.getTexture(meta);  // 读取纹理 URL，无则返回 null
```

---

## 物品发光

无需附魔即可让物品发光，跨版本统一（高版本用 glint override 组件，低版本用隐藏附魔）。

```java
IGlintNMS glint = AsteroidAPI.getGlintNMS();

ItemMeta meta = item.getItemMeta();
glint.setGlint(meta, true);          // 开启发光
boolean g = glint.hasGlint(meta);    // 是否发光
glint.removeGlint(meta);             // 移除发光
item.setItemMeta(meta);
```

---

## 物品属性修饰符

向物品 Meta 写入原版属性修饰符（穿戴 / 手持时生效），跨版本统一（1.20.4 及以下用 UUID，1.21+ 用 ResourceLocation）。

```java
IAttributeItemNMS attrItem = AsteroidAPI.getAttributeItemNMS();

ItemMeta meta = item.getItemMeta();
// 属性名 / key / 数值 / operation(0=加法, 1=基础乘法, 2=最终乘法) / 槽位
attrItem.addModifier(meta, "minecraft:generic.max_health", "myplugin:hp", 4.0, 0, "hand");
// slot 可为 "hand","head","chest","legs","feet","offhand"；传 null 表示所有槽位
attrItem.addModifier(meta, "minecraft:generic.attack_damage", "myplugin:dmg", 2.0, 0, null);

// 移除某属性的修饰符
attrItem.removeModifier(meta, "minecraft:generic.max_health");
item.setItemMeta(meta);
```

---

## FakeOp

在服务端主线程上以玩家身份执行一条受信任的命令。命令不带开头的 `/`。FakeOp 不会把玩家加入 OP 名单，也不会为临时授权读写 `ops.json`。

```java
FakeOp.execute(player, "gamemode creative");       // 默认等级 4
FakeOp.execute(player, "give @s diamond 64", 2);   // 指定等级
```

请传入当前在线的玩家。原版命令使用指定的权限等级，`@s` 指向该玩家。已有 OP 按原权限执行。

Bukkit 插件命令收到当前连接的原始 `Player`，可以直接用它查找会话或打开界面。命令同步执行期间，同一线程上的事件监听器也能看到该玩家的临时权限，`isOp()` 和 `hasPermission(...)` 都会返回 `true`。异步任务不继承临时权限。命令返回或抛出异常后，后续任务按玩家原有的权限执行。

只执行服务端确定的命令，不要直接拼接玩家输入。命令本身的效果会保留，例如执行 `op` 或 `deop` 仍会修改名单。

---

## Folia 调度器

自动检测运行环境（Folia / Paper / Spigot），选择正确的调度方式：

```java
// 全局 / 主线程
FoliaScheduler.runTask(plugin, () -> {});
FoliaScheduler.runTaskLater(plugin, () -> {}, 20L);
FoliaScheduler.runTaskTimer(plugin, () -> {}, 0L, 20L);

// 实体区域（Folia 下在实体所在区域线程执行）
FoliaScheduler.runEntityTask(plugin, entity, () -> {});

// 位置区域
FoliaScheduler.runLocationTask(plugin, location, () -> {});

// 异步
FoliaScheduler.runAsync(plugin, () -> {});
FoliaScheduler.runAsyncLater(plugin, () -> {}, 20L);
Object task = FoliaScheduler.runAsyncTimer(plugin, () -> {}, 0L, 20L);

// 取消
FoliaScheduler.cancelTask(task);
```

### 平台检测

```java
PaperCompat.isPaper();   // 是否 Paper
PaperCompat.isFolia();   // 是否 Folia
PaperCompat.isSpigot();  // 是否纯 Spigot
```
