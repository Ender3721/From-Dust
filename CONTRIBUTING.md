# 参与寸土工坊 · Contributing to From Dust

[English instructions](#english) · [查看可认领任务](https://github.com/Ender3721/From-Dust/issues) · [按玩法找源码](GUIDE.md#继续开发)

喜欢某个玩法，可以直接从它入手。改一句翻译、提交一段能复现问题的操作，或者写一个测试，都能帮到项目。

## 第一次提交

1. 在 [Issues](https://github.com/Ender3721/From-Dust/issues) 搜一下有没有人正在做。想接手就留言说明打算改哪一块。涉及存档格式、网络消息或整条成长路线时，先发个方案，方便其他人一起讨论。
2. 在 GitHub 点 **Fork**，克隆自己的副本。在新分支上改动，尽量让一次 PR 只解决一个问题。
3. 提交到自己的分支，然后向 `Ender3721/From-Dust` 的 `main` 发起 Pull Request。写明改动前后的区别、如何验证，关联对应的 Issue。界面改动最好带截图。

## 开发环境

安装 64 位 **JDK 21**，运行 `java -version` 确认版本。用 IntelliJ IDEA 打开含 `settings.gradle` 的目录，Gradle JVM 选 JDK 21。仓库自带 Gradle Wrapper。首次运行需要联网下载依赖和游戏资源。

| 目的 | Windows PowerShell | Linux / macOS |
| --- | --- | --- |
| 只跑单元测试 | ` .\gradlew.bat test ` | `./gradlew test` |
| 启动开发客户端 | ` .\gradlew.bat runClient ` | `./gradlew runClient` |
| 构建并测试 | ` .\gradlew.bat build ` | `./gradlew build` |

从 GitHub 的 ZIP 解压后，若系统提示权限不足，先运行 `chmod +x gradlew`。成品在 `build/libs/`。Windows 也可以双击 [启动测试.bat](启动测试.bat)。

## 试玩存档

开发存档和个人游戏目录分开。首次试玩用下面的脚本，或把对应 ZIP 解压到 `run/saves/`，保留压缩包内的顶层目录。例子为 `run/saves/FromDust-Meridian/level.dat`。

| 场景 | Windows | 其他系统先解压，再运行 |
| --- | --- | --- |
| 挖第一块土 | [从零出发.bat](从零出发.bat) | [Start](demo/FromDust-Start.zip) · `./gradlew runClient -Ptrailhead` |
| 战斗与瞬移 | [体验远征.bat](体验远征.bat) | [Outpost](demo/FromDust-Outpost.zip) · `./gradlew runClient -Poutpost` |
| 锻造、背包与领域 | [体验试炼.bat](体验试炼.bat) | [Armory](demo/FromDust-Armory.zip) · `./gradlew runClient -Parmory` |
| 查看满级产线 | [体验终局.bat](体验终局.bat) | [Factory](demo/FromDust-Factory.zip) · `./gradlew runClient -Pshowcase` |
| 直接打星钟 | [体验终焉.bat](体验终焉.bat) | [Meridian](demo/FromDust-Meridian.zip) · `./gradlew runClient -Pmeridian` |

机器归默认开发角色 `Dev` 所有。试星钟时，拿第 1 格的召唤核心，右键地面放下。松开，再对着核心右键。想重置进度，退出游戏后给旧存档目录改名留存，再重新解压。

## 改完怎么验证

- **数值和规则**。在 [JUnit 测试目录](src/test/java/dev/ender3721/mcmod) 补充边界情况。比如改星钟刷怪节奏时，用 [TrialWavesTest](src/test/java/dev/ender3721/mcmod/TrialWavesTest.java) 检查不同清怪速度下是否仍有五波。
- **语言和资源**。同步检查 [简体中文](src/main/resources/assets/mcmod/lang/zh_cn.json) 和 [English](src/main/resources/assets/mcmod/lang/en_us.json) 的键名及占位符。构建后用 Python 3.13 运行 `python -X utf8 -B tools/packagetest/check.py`，检查实际 JAR 里的内容。
- **机器、背包或多人逻辑**。Windows 可运行 `.\tools\servertest\verify.ps1`，它会在临时世界里启动 NeoForge GameTest。涉及物品转移时，请写清转移前后两边的数量，确认没有复制或丢失。
- **界面**。在游戏里看看中英文和不同界面尺寸下文字能否看全。记录分辨率、GUI 缩放和复现步骤。更多检查见[验证记录](docs/验证记录.md)。

提交前运行 `git diff --cached` 看看暂存了哪些内容。请勿上传个人存档、本机配置、登录信息和原始日志。反馈问题时，贴出删掉用户名、路径、服务器地址和令牌后的相关几行即可。

## English

Fork the repository, clone your fork, and create a branch. Pick an [open issue](https://github.com/Ender3721/From-Dust/issues) or describe your idea in English or Chinese. A reproducible playtest report is useful even without a patch.

With a 64-bit JDK 21, run `./gradlew build` and `./gradlew runClient` from the project root. On Windows use `.\gradlew.bat` in place of `./gradlew`. The first run downloads dependencies. The mod JAR is in `build/libs/`.

To go straight to the boss, extract [FromDust-Meridian.zip](demo/FromDust-Meridian.zip) into `run/saves/` so that `FromDust-Meridian/level.dat` is inside that directory. Run `./gradlew runClient -Pmeridian` with the default Dev player. Place the core from slot one, release the button and right-click the core again. Windows users can run [体验终焉.bat](体验终焉.bat) to extract and launch the world.

For resource changes, run `python -X utf8 -B tools/packagetest/check.py` with Python 3.13 after building. For multiplayer changes, the Windows script `.\tools\servertest\verify.ps1` runs isolated GameTests. Submit a focused pull request to `main` with reproduction steps, checks performed and screenshots for UI changes. Remove identifying information and tokens from logs.

## 授权 · License

提交前请确认你有权分享改动，原创贡献可按项目现有的 [PolyForm Noncommercial 1.0.0](LICENSE) 许可分发。外部素材请注明来源和许可，保留[署名通知](NOTICE.txt)。请勿提交游戏本体或未经授权的素材。

Contribute only material you have the right to share under the project's [noncommercial license](LICENSE). Credit third-party assets, document their licenses and preserve the [required notice](NOTICE.txt).
