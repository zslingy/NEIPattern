# NEI Pattern

Minecraft 1.7.10 · GT New Horizons · Applied Energistics 2 的**样板上传**模组。

在 AE2 图案终端上多出两个按钮：打开目标列表、自动上传。样板编码后不必手动跑去插机器，直接从终端投递到 ME 网络里的接收端，并在界面上核对路线、绑定接收端、撤回上一次上传。

本模组由 [GTNH-ECO (neoecoae)](https://github.com/Yang120231/GTNH-ECO-1.7.10) 的样板上传功能剥离而来，按 GPL-3.0 发布。

## 支持的接收端

| 接收端 | 来源模组 |
| --- | --- |
| ME 接口 / ME 二合一接口 | AE2 / AE2FC |
| 装配矩阵、分子装配室（合成样板） | AE2 |
| 多方块材料订单（接口 → 容器） | AE2 |
| 样板输入总线、样板输入总成（含电路校验） | GT5-Unofficial |
| 可编程样板舱室 | Programmable Hatches |
| 超级样板输入总成 | GT-Not-Leisure |
| 跨配方池总成（样板写入配方池） | GT Never Reset |
| ECO 样板域、大型集成工作站接口、样板总线 | Neo ECO AE Extension（可选） |

没有安装对应模组时，该类接收端不会出现在列表里，也不需要额外配置。

## 必需与可选依赖

必需：

- Applied Energistics 2（`rv3-beta-1104-GTNH` 编译/验证）
- Not Enough Items（`2.8.175-GTNH`）
- ModularUI2（`2.3.96-1.7.10`）
- GTNHLib（`0.11.58`）

可选：GT5-Unofficial、AE2FC、NotEnoughEnergistics、Programmable Hatches、GT-Not-Leisure、GT Never Reset、Neo ECO AE Extension。

## 工作原理

1. 在 NEI 里 Shift 点击配方填进 AE2 图案终端；`NeiPatternRouteMixin` 抓住这一次填充的配方来源（GT 配方表、电路、NEI 类别与关联机器），发给服务端。
2. 终端编码样板时，服务端会话把「样板 + 来源」绑定在一起。
3. 点「自动上传」或「打开目标列表」后，服务端只枚举当前 ME 网络上的接收端，逐个做配方/槽位/电路匹配，评分后返回列表。
4. 选定目标即写入真正的样板槽位，回执保存在玩家身上，可撤回。

## 与 Neo ECO AE Extension 共存

两个模组自带同一套终端按钮。检测到 `neoecoae` 时，NEI Pattern 会隐藏自己的两个按钮（网络通道和服务端逻辑仍然注册，不影响其他入口），启动日志会说明这一点。想强制画出来做对比，把配置里的 `forceEnableButtons` 设为 `true`。

## 配置文件

`config/neipattern.cfg`

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `general.forceEnableButtons` | `false` | 装了 neoecoae 时仍绘制上传按钮 |
| `buttons.buttonOffsetX` | `51` | 按钮相对 AE2 编码按钮的水平偏移 |
| `buttons.buttonOffsetY` | `9` | 按钮相对 AE2 编码按钮的垂直偏移 |

## 构建

需要 JDK 17 以上（工程按 25 配置）与网络访问 GTNH Maven。

```bash
./gradlew build
```

产物：`build/libs/neipattern-<version>.jar`。

ECO 适配层要在编译期看到 ECO 的类，因此需要把 ECO 的发布 jar 放到 `libs/neoecoae-<version>.jar`（脚本会用 RFG 反混淆后再交给编译器，不进产物包）。改版本时同步修改 `build.gradle.kts` 里的文件名。

## 安装

把 jar 丢进 `mods/` 即可，客户端与服务端都要装。上传是服务端逻辑 + 客户端界面，只在一边装不会崩，但功能不完整。

## 致谢

样板上传的原始设计与实现来自 Neo ECO AE Extension（`cn.dancingsnow.neoecoae`）。本仓库只保留这条链路，去掉了 ECO 的存储、CPU、规划器与多方块部分。
