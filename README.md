# mite-mappings

为 MITE 195 和 196（Minecraft 1.6.4）生成 Tiny v2 映射。FishLoader 4.0.1 的 MCP 运行时名称对应 Loom 的 `intermediary`，Yarn 开发名称对应 `named`。

## 开发映射

默认使用 MCP 名称。Fish Loom 可直接声明 `mappings "org.moddedmite:intermediary:196:v2"`，新版插件省略映射依赖也会选择 MCP。要使用 Yarn，显式声明 `mappings "org.moddedmite:yarn:196+build.1:v2"`。源码、Mixin 和访问规则须使用同一套命名。

`generateMappings` 生成 `build/mappings/mcp-dev.tiny`（Tiny v2，intermediary → named），按 `mappings/mcp-packages.tsv` 分包，默认保留 MCP 简名及成员名称，并验证往返转换后的类、成员与运行时一致。`snapshots/mcp-195.tiny` 和 `snapshots/mcp-196.tiny` 保存对应版本的基础映射，`verifyMappings` 逐字节检查快照。已有的 Yarn、merged 和发布坐标保持不变。

分包表第三列可指定开发类名。`chk` 和 `siz` 分别使用人工命名的 `net.minecraft.mite.MITEChecksum` 和 `net.minecraft.mite.MITESize`。这两个别名来自缩写，具体用途未经证实，字段及运行时名称不变。

如有可用的本地 MCP 8.11 数据，构建后可用 Python 3 导入 1.6.4 客户端注释和参数名。

```sh
python3 import_mcp.py /path/to/mcp811/conf
# 195 使用独立目录
python3 import_mcp.py /path/to/mcp811/conf build/195/mappings
```

脚本根据 merged.tiny 中的混淆类名、成员名、方法描述符和 MCP 名称匹配 client.srg、CSV 与 joined.exc，保留 MITE 的命名。字段 SRG 不含类型。结果写入同目录的 mcp811.tiny。支持本地映射的 Fish Loom 可传入 `-PfishMcpTiny=/absolute/path/to/mcp811.tiny`。常规 Yarn 发布不会包含本地文件。

### 分包版 MCP 候选包

使用 JDK 21，传入 MCP 8.11 的 conf 路径。以下任务只生成本地 Maven 目录及校验文件，不会上传。

```sh
./gradlew stageMcpPublication -PmcpConf=/path/to/mcp811/conf
./gradlew stageMcpPublication -PmcpConf=/path/to/mcp811/conf -PgameVersion=195
```

196 的输出为 `build/mcp-publication`，195 的输出为 `build/195/mcp-publication`。支持分包版的 Fish Loom 使用 `mappings "org.moddedmite:mcp:196+build.1:v2"`，195 使用对应版本。仓库还需要同版本的 intermediary。后续独立递增 `-PmcpBuild=2`，无需修改 Yarn 版本。

## 构建

映射生成器使用 JDK 21，FishLoader 使用 JDK 25。将 `JAVA_HOME` 指向 JDK 25，`JAVA21_HOME` 指向 JDK 21。默认按相邻仓库布局查找原始 MITE 196 和 FishLoader 构建的 MCP 端。已有这两份 Jar 时可跳过第一条命令。

```sh
(cd ../FishModLoader && sh gradlew prepareMite verifyMite -PfishMcpBootstrap=../mite-mappings/mappings/mcp.tiny)
export JAVA_HOME="$JAVA21_HOME"
./gradlew build stageMappingsPublication
```

也可以显式指定路径。

```sh
./gradlew build -PmiteJar=/path/to/official.jar -PmcpJar=/path/to/mcp.jar
```

默认路径是 `../FishModLoader/build/mite-patcher/1.6.4-MITE.jar` 与 `../FishModLoader/build/generated/mite/1.6.4-MITE.jar`。游戏 Jar 仅用于校验。发布候选文件在 `build/distributions/`，不要分发游戏 Jar 或整个构建目录。

## MITE 195

先用 Fish Loom 的 mite-patcher 合成原版混淆端。使用 JDK 21 执行以下命令。两个版本共用 MCP 规则，各自按实际字节码生成 Tiny v2。195 默认从 MCP 规则生成参考端，也可通过 `-PmcpJar` 提供独立参考端校验。

```sh
./gradlew build stageMappingsPublication -PgameVersion=195 -PmiteJar=/path/to/mite-195.jar
```

195 的本地仓库位于 `build/195/distributions/`，坐标为 `org.moddedmite:intermediary:195:v2` 和 `org.moddedmite:yarn:195+build.1:v2`。

## 196 产物

游戏版本统一写作 `196`。Intermediary 使用游戏版本，Yarn 额外带有映射构建号。更新开发名称时递增 [gradle.properties](gradle.properties) 中的正整数 `yarnBuild`。安装包仍使用原有版本 `1.6.4-R196`。

| 本地文件 | Maven 坐标 |
| --- | --- |
| `build/libs/intermediary-196-v2.jar` | `org.moddedmite:intermediary:196:v2` |
| `build/libs/yarn-196+build.1-v2.jar` | `org.moddedmite:yarn:196+build.1:v2` |

两个映射包各含 `mappings/mappings.tiny` 和清单。Intermediary 另含 `mappings/mcp.tiny` 原始快照，FishLoader 在构建时校验并提取它。只在首次生成映射的准备步骤中使用 `fishMcpBootstrap`。后续 Loader 构建直接读取本地暂存或已发布的 Maven 制品。构建还会生成以下文件。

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

## 正式发布与演练

`stageMappingsPublication` 先执行本地测试发布，再对照生成的 Tiny 文件、固定的 MITE 196 Intermediary 摘要和 Maven 坐标检查产物。任务只把这两个版本的 POM 和 `v2` Jar 按 Maven 路径复制到 `build/distributions/`，同时生成 `SHA256SUMS`。生成器、游戏 Jar、合并映射和审计报告均留在本地。

使用 Python 3 和 Maven 3.9，可在上一步构建后演练整个发布过程。第一条命令将两个模块安装到独立的文件仓库。第二条命令使用临时仓库验证首次发布、重复执行、仅增加 Yarn、同版本冲突、缺失文件和校验失败。

```sh
python3 .github/scripts/publish.py 196+build.1 --local-repository build/rehearsal
python3 -B .github/scripts/test_publication.py 196+build.1
```

[GitHub Actions](.github/workflows/mappings.yml) 在推送到 `main`、提交 PR 或手动选择分支时只执行验证和本地演练。CI 通过固定的 FishLoader 提交 `2831a6e` 准备 MITE 196 和 MCP 参照端，逐字节比较内置 MCP 文件与本仓库快照。这个提交仅用于生成校验输入，Mod 开发使用 FishLoader 4.0.1。

发布目标为 [ModdedMITE Releases](https://maven.limingzxc.top/repository/maven-releases/)。维护者按以下步骤发布。

1. 在 GitHub 的 `maven-release` 环境设置 `MAVEN_USERNAME` 和 `MAVEN_PASSWORD`。建议启用环境审批，并在 Maven 仓库端禁止覆盖已发布版本。
2. 在已合入 `main` 的提交上创建与 Yarn 版本完全相同的标签，例如 `196+build.1`。推送标签不会自动发布。
3. 手动运行 **Verify and publish MITE mappings** 并选择该标签。工作流核对版本、标签指向和候选文件摘要，使用同次运行中已经验证的文件发布，随后回读核对。

发布前先检查两个模块。若 POM、Jar 均已存在且内容相同，则跳过该模块。同坐标内容不同、只存在一个文件或仓库查询失败都会中止。首次发布后更新 Yarn 时保持 Intermediary 不变，只递增 `yarnBuild`。若上传中断造成单个版本不完整，请先由仓库维护者核对该版本，再重新运行。

## 输入与维护

- `mappings/mcp.tiny` 是 FishLoader 内置映射的快照。它的目标列虽然叫 named，但表示 MCP。升级 Loader 时重新比较快照与参照 Jar。若 MCP 发生变化，需要先核对运行时兼容性，不能直接覆盖既有 Intermediary。
- `mappings/yarn_mite_fix.tiny` 提供首选开发名、参数和注释。
- `mappings/mcpToyarn.tiny` 使用省略 net/minecraft/ 的 MCP 类名、MCP 成员名和原始 JVM 描述符。生成器以实际声明为准，补充 Yarn 缺失的名称，忽略退回原混淆名的候选。相同条目去重，冲突条目报错。
- `mappings/overrides.tiny` 存放经过验证的例外，使用完整 MCP 描述符。MITE 196 的 ICommandSender.getEntityWorld 映射为 CommandSource.getCommandWorld。使用 getWorld 会与 Entity.getWorld 合并，使用 getEntityWorld 又会与 TileEntity 的 getWorldObj 对应的 Yarn 方法合并。
- 无开发名时沿用 MCP，重写方法由 Tiny Remapper 传播。省略无变化且没有文档的成员。报告中 undeclared 表示在指定 owner 上没有对应声明，也可能是继承引用或其他版本的签名。

## 校验

`generateMappings` 复现 FishLoader 的 MCP 端，比较生成的 intermediary 与参照 Jar，验证 MCP → Yarn → MCP 往返以及 official → named 直达和两步转换的一致性。比对覆盖类名、声明的字段和方法签名、方法体中按顺序出现的普通字段及方法指令引用。任何差异都会使构建失败。

`verifyMappings` 另外检查两个产物的文件名、包内文件、命名空间、两层映射之间的完整类名集合、类数量和关键 API 名称。运行 `./gradlew check` 可执行全部校验。此阶段不验证分包后的访问权限、反射字符串、Mixin 或客户端启动。
