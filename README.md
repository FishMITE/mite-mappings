# mite-mappings

为 `MITE-196`（Minecraft 1.6.4，MITE R196）生成 Tiny v2 映射。FishLoader 4.0.0 的 MCP 运行时名称对应 Loom 的 `intermediary`，Yarn 开发名称对应 `named`。

## 构建

使用 JDK 21 和仓库中的 Gradle Wrapper。需要两份本地游戏 Jar，分别为原始 R196 和 FishLoader 构建得到的 MCP 端。默认按相邻仓库布局查找，已有两份 Jar 时可以直接运行第二行。

```sh
(cd ../FishModLoader && sh gradlew prepareMite)
./gradlew build
```

也可以显式指定路径。

```sh
./gradlew build -PmiteJar=/path/to/official.jar -PmcpJar=/path/to/mcp.jar
```

默认路径是 `../FishModLoader/build/mite-patcher/1.6.4-MITE.jar` 与 `../FishModLoader/build/generated/mite/1.6.4-MITE.jar`。游戏 Jar 仅用于本地校验。请只分发 `build/libs` 下的映射产物。

## 产物

游戏版本统一写作 `MITE-196`。Intermediary 使用游戏版本，Yarn 额外带有映射构建号。更新开发名称时递增 `build.gradle` 中的 `yarnBuild`。安装包仍使用原有版本 `1.6.4-R196`。

| 本地文件 | Maven 坐标 |
| --- | --- |
| `build/libs/intermediary-MITE-196-v2.jar` | `org.moddedmite:intermediary:MITE-196:v2` |
| `build/libs/yarn-MITE-196+build.1-v2.jar` | `org.moddedmite:yarn:MITE-196+build.1:v2` |

两个映射包各含 `mappings/mappings.tiny` 和清单。构建还会生成以下文件。

| 文件 | 内容 |
| --- | --- |
| `build/mappings/intermediary.tiny` | official → intermediary |
| `build/mappings/yarn.tiny` | intermediary → named，使用完整 MCP 包名及描述符 |
| `build/mappings/merged.tiny` | official → intermediary、named 三列映射 |
| `build/mappings/audit.tsv` | 优先级选择、回退、覆盖规则、未匹配条目 |

## 发布到本地测试仓库

使用 JDK 21 执行以下命令。构建会先校验两个 Tiny v2 包，再把带有 `v2` 分类器的 Jar 和各自的 POM 写入 `build/test-maven`。

```sh
./gradlew build publishAllPublicationsToTestRepository
```

Fish Loom 的集成测试默认读取这个仓库。`clean` 后需要重新发布。也可以用 `publishToMavenLocal` 写入本机 Maven 仓库。发布内容不含游戏 Jar、生成器及其依赖。清单中的 `Minecraft-Version-Id` 记录游戏版本。已发布的 Intermediary 应保持不变，更新 Yarn 时只递增 `yarnBuild`。

## 输入与维护

- `mappings/mcp.tiny` 是 FishLoader 内置映射的快照。它的目标列虽然叫 named，但表示 MCP。升级 Loader 时同步更新快照与参照 Jar。
- `mappings/yarn_mite_fix.tiny` 提供首选开发名、参数和注释。
- `mappings/mcpToyarn.tiny` 使用省略 net/minecraft/ 的 MCP 类名、MCP 成员名和原始 JVM 描述符。生成器以实际声明为准，补充 Yarn 缺失的名称，忽略退回原混淆名的候选。相同条目去重，冲突条目报错。
- `mappings/overrides.tiny` 存放经过验证的例外，使用完整 MCP 描述符。R196 的 ICommandSender.getEntityWorld 映射为 CommandSource.getCommandWorld。使用 getWorld 会与 Entity.getWorld 合并，使用 getEntityWorld 又会与 TileEntity 的 getWorldObj 对应的 Yarn 方法合并。
- 无开发名时沿用 MCP，重写方法由 Tiny Remapper 传播。省略无变化且没有文档的成员。报告中 undeclared 表示在指定 owner 上没有对应声明，也可能是继承引用或其他版本的签名。

## 校验

`generateMappings` 复现 FishLoader 的 MCP 端，比较生成的 intermediary 与参照 Jar，验证 MCP → Yarn → MCP 往返以及 official → named 直达和两步转换的一致性。比对覆盖类名、声明的字段和方法签名、方法体中按顺序出现的普通字段及方法指令引用。任何差异都会使构建失败。

`verifyMappings` 另外检查两个产物的文件名、包内文件、命名空间、类数量和关键 API 名称。运行 `./gradlew check` 可执行全部校验。此阶段不验证分包后的访问权限、反射字符串、Mixin 或客户端启动。
