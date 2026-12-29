# 寸土工坊 · From Dust

**徒手挖下第一块土的 1/64，最后带着整座工厂去打 Boss。**

Minecraft Java 1.21.1 · NeoForge 21.1.132 · Java 21 · 作者 **Zwit**

[下载 0.10.2](https://github.com/Ender3721/From-Dust/releases/tag/v0.10.2) · [玩法手册](GUIDE.md) · [参与开发](CONTRIBUTING.md) · [认领任务](https://github.com/Ender3721/From-Dust/issues) · [English](#english)

| 第一粒微尘 | 11 条产线 | 终焉星钟 |
| :---: | :---: | :---: |
| [![草地上第一次挖掘，左上角显示 1/64](docs/screenshots/v6/first-chip.png)](GUIDE.md#从第一块土到第一条产线) | [![工厂内的机器向下方箱子出货](docs/screenshots/hall.png)](GUIDE.md#机器怎么配) | [![在星钟的攻击范围中寻找安全的青环](docs/screenshots/v101/ring.png)](GUIDE.md#怎么躲招) |

平时，你用微尘升级挖掘能力，造出第一台机器。机器可以往箱子里送材料，也可以把产物磨成微尘。等你把产线搬进自己的领域，工厂就成了最终战的一部分。

**开战时，星钟会暂时封存你的装备和积蓄。** 机器还在转。你有 30 秒重建战力，接着要应付五波敌人。星钟掉到半血，微尘和能力再次归零，这次你能带上刚打出来的装备。你会先升传动，还是先锻一把剑？

## 一起开发

欢迎写 NeoForge 模组的朋友，也欢迎第一次提 PR 的玩家。挑一个感兴趣的问题，在 [Issues](https://github.com/Ender3721/From-Dust/issues) 留言说说想怎么做。中文、English 都可以。

| 想试试什么 | 从哪里开始 |
| --- | --- |
| 第一次贡献，检查中英文提示里的数字有没有漏掉 | [打包检查脚本](tools/packagetest/check.py) · [入门任务](https://github.com/Ender3721/From-Dust/labels/good%20first%20issue) |
| 做客户端界面，让小地图和工坊状态栏能同时看清 | [WorkshopHud.java](src/main/java/dev/ender3721/mcmod/client/WorkshopHud.java) |
| 写服务端测试，验证换箱子时机器有没有吞货 | [MillEntity.java](src/main/java/dev/ender3721/mcmod/MillEntity.java) · [GameTest](tools/servertest/java/dev/ender3721/mcmod/ServerChecks.java) |
| 只想试玩，帮忙看新手在哪一步卡住 | [开局路线](GUIDE.md#从第一块土到第一条产线) · [提交反馈](https://github.com/Ender3721/From-Dust/issues/new/choose) |

[搭建开发环境](CONTRIBUTING.md) · [按玩法找源码](GUIDE.md#继续开发) · [历史验证记录](docs/验证记录.md) · [构建结果](https://github.com/Ender3721/From-Dust/actions/workflows/build.yml)

## 开始玩

1. 在 [Releases](https://github.com/Ender3721/From-Dust/releases/tag/v0.10.2) 下载 **`mcmod-0.10.2.jar`**，放进对应 NeoForge 实例的 `mods` 目录。同一实例只保留一个版本。联机时客户端和服务端都安装。
2. 新建生存世界，对准泥土或草方块**按住左键**。松手后进度还在，挖满一块得到 64 微尘。
3. 按 **G → 成长 → 采掘能力** 买石刮片。想直接打 Boss，可以用源码中的[终焉试炼存档](CONTRIBUTING.md#试玩存档)。

## English

**From Dust** is an incremental survival mod for Minecraft Java 1.21.1 on NeoForge 21.1.132. Mine one sixty-fourth of a block at a time, automate production, then rebuild your loadout mid-fight while your machines keep running.

[Download the JAR](https://github.com/Ender3721/From-Dust/releases/tag/v0.10.2) and place it in `mods`. In survival, hold left click on dirt, collect 64 dust and press **G**. To try the boss fight directly, use the bundled [developer worlds](CONTRIBUTING.md#english).

We welcome [pull requests and playtest reports](CONTRIBUTING.md#english) in English or Chinese. Start with a [good first issue](https://github.com/Ender3721/From-Dust/labels/good%20first%20issue) or explore [NeoForge tasks](https://github.com/Ender3721/From-Dust/labels/help%20wanted).

## 许可 · License

原创代码、配乐和美术采用 [PolyForm Noncommercial 1.0.0](LICENSE)。允许按条款非商业使用、修改和分享。分发时请附上许可全文或许可网址，保留 [NOTICE.txt](NOTICE.txt) 中的署名通知。第三方材料遵循各自的许可。

Source available for **noncommercial use** under [PolyForm Noncommercial 1.0.0](LICENSE). Keep the [required notice](NOTICE.txt) and include the license or its URL when redistributing. Third-party materials retain their own licenses.
