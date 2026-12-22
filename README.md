# mite-mappings

生成、校验和打包 Minecraft 1.6.4 的 **MITE R196 和 R195** Tiny v2 映射。

## 在模组项目中使用

以 MITE R196 为例，在 Fish Loom 项目的 `build.gradle` 中选择一条映射依赖。

```groovy
dependencies {
    // 使用 MCP 运行时名称
    mappings "org.moddedmite:intermediary:196:v2"

    // 如需 Yarn 开发名称，注释上一条依赖并启用下一条
    // mappings "org.moddedmite:yarn:196+build.1:v2"
}
```

切换后，在模组项目中运行 `./gradlew genSources`，再刷新 IDE 中的 Gradle 项目。

## 从源码构建 R196 映射

构建工具使用 **JDK 21**。

### 1. 准备两份游戏 JAR

两份文件应来自同一版本的游戏。

- `mite.jar` 是已合成 MITE R196 补丁、保留原始混淆名的游戏文件。
- `mcp.jar` 是同一份游戏经 MCP 重映射后的参考文件。

可通过 Gradle 参数指定文件路径。

| 参数 | 默认路径 |
| --- | --- |
| `-PmiteJar` | `../FishModLoader/build/mite-patcher/1.6.4-MITE.jar` |
| `-PmcpJar` | `../FishModLoader/build/generated/mite/1.6.4-MITE.jar` |

### 2. 构建并校验

```sh
./gradlew build -PmiteJar=libs/mite.jar -PmcpJar=libs/mcp.jar
```

执行其他任务时也要带上相同的路径参数。若使用上表中的默认路径，直接运行 `./gradlew build` 即可。

遇到 `Expected MITE 196 game JAR` 时，说明输入文件的 SHA-256 与预期不符。检查 `-PmiteJar` 是否指向合成后的混淆版 R196，排除原版 Minecraft、安装包和已重映射的文件。

### 3. 查看构建结果

默认版本由 [gradle.properties](gradle.properties) 指定。R196、Yarn 构建号 1 对应以下文件。

| 文件 | 内容 |
| --- | --- |
| `build/libs/intermediary-196-v2.jar` | 运行时映射和 FishLoader 使用的原始 MCP 快照 |
| `build/libs/yarn-196+build.1-v2.jar` | Yarn 开发映射 |
| `build/mappings/intermediary.tiny` | 原始混淆名到 MCP 名称 |
| `build/mappings/yarn.tiny` | MCP 名称到 Yarn 名称 |
| `build/mappings/merged.tiny` | 包含三个命名空间的合并映射 |
| `build/mappings/audit.tsv` | 名称来源、回退、覆盖和未匹配条目 |

两个 JAR 中的映射入口均为 `mappings/mappings.tiny`。Intermediary 还包含 `mappings/mcp.tiny`。

## 构建 R195 映射

R195 只需提供已合成的混淆版游戏 JAR。省略 `-PmcpJar` 时，生成器会根据仓库中的 MCP 规则生成参考端。也可显式指定 R195 的 MCP 参考文件进行独立校验。

```sh
./gradlew build -PgameVersion=195 -PmiteJar=libs/mite-195.jar
```

R195 的输出位于 `build/195/`，目录结构与 R196 相同。对应坐标为 `org.moddedmite:intermediary:195:v2` 和 `org.moddedmite:yarn:195+build.1:v2`。

## 修改和验证映射

根据要修改的内容选择 [mappings/](mappings/) 下的文件。

| 文件 | 用途 |
| --- | --- |
| `yarn_mite_fix.tiny` | 首选的 Yarn 开发名、参数名和注释 |
| `mcpToyarn.tiny` | 补充缺失的开发名，使用省略 `net/minecraft/` 的 MCP 类名、MCP 成员名和原始 JVM 描述符 |
| `overrides.tiny` | 修正已确认的命名冲突，使用完整 MCP 描述符 |
| `mcp.tiny` | FishLoader 的 MCP 快照，目标列虽标为 `named`，实际表示 MCP 运行时名称 |

修改后执行校验，再查看 `build/mappings/audit.tsv`，确认名称来源和覆盖结果。

```sh
./gradlew check -PmiteJar=libs/mite.jar -PmcpJar=libs/mcp.jar
```

- `generateMappings` 生成映射，比较 MCP 参考端，验证 MCP 到 Yarn 的往返转换，以及直接转换和分步转换的一致性。
- `verifyMappings` 检查映射包结构、命名空间、类集合和关键 API 名称。运行 `check` 会执行这两项任务。

找不到开发名时，生成器会沿用 MCP 名称。报告中的 `undeclared` 表示指定类没有直接声明该成员，可继续检查父类和游戏版本。构建校验不覆盖反射、Mixin、访问权限或游戏启动。

## 本地测试和发布

| Gradle 任务 | 结果 |
| --- | --- |
| `publishAllPublicationsToTestRepository` | 写入 `build/test-maven/`，供 Fish Loom 集成测试使用，执行 `clean` 后需重新生成 |
| `publishToMavenLocal` | 安装到本机 Maven 仓库 |
| `stageMappingsPublication` | 执行测试发布并校验制品，在 `build/distributions/` 暂存两个映射包、POM 和 `SHA256SUMS` |

只修改 Yarn 开发名时，递增 [gradle.properties](gradle.properties) 中的 `yarnBuild`，保留 `gameVersion`。暂存任务会检查 Intermediary 摘要，防止更改已发布的运行时名称。

## 许可证

本项目采用 [MIT 许可证](LICENSE)。第三方内容保留各自的许可条款。
