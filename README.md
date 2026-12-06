# NEI Pattern

Minecraft 1.7.10 · GT New Horizons · Applied Energistics 2 的**样板上传 + NEI 配方页编码**模组。

在 AE2 图案终端上多出两个按钮：打开目标列表、自动上传。样板编码后不必手动跑去插机器，直接从终端投递到 ME 网络里的接收端，并在界面上核对路线、绑定接收端、撤回上一次上传。

在 NEI 配方页上多出一个小按钮：点一下就把这条配方编码成 AE2 样板并上传到匹配的接收端（不需要开着图案终端），Shift + 点击则只编码、不上传。

本模组由 [GTNH-ECO (neoecoae)](https://github.com/Yang120231/GTNH-ECO-1.7.10) 的样板上传功能剥离而来，按 GPL-3.0 发布。

## NEI 配方页编码

| 操作 | 结果 |
| --- | --- |
| 点击配方页面右侧的小按钮（在 NEI 的「合成表覆盖」「收藏」两个按钮上方） | 编码成样板，并立刻上传到 ME 网络上匹配的接收端 |
| Shift + 点击 | 只编码，不上传：样板放进玩家背包（背包满则掉在脚下） |

- **不需要开着图案终端**：服务端用 `PatternEncodingHelper` 驱动一个临时终端来编码，空白样板按「图案终端的空白槽 → 玩家背包 → ME 网络」的顺序取用，取不到就不消耗任何东西。
- **GT 机器配方**直接读页面背后的 `GTRecipe`（物品、流体、必得产物一次读全，电路照页面所示保留）；其他模组与工作台配方读 NEI 页面上的槽位。
- **工作台配方**保留 3×3 摆放位置，编码的是合成样板；无法可靠还原摆放的页面不会被强行当合成样板。
- **仅收录必定产出**：带概率的副产物不会写进样板，否则样板会一直等待可能永远不出现的产物。
- 按钮变蓝表示当前 ME 网络里已经有这条配方的样板（服务端核对配方内容，不是看一眼就变色）。
- **配方页左下六个开关**：配方细分、可合成材料优先、可合成材料高亮、矿辞替换、用作替换、临时禁用配方轮询。最后一个默认开启：鼠标停在编码按钮上时，那一页立刻停止轮换「任一」材料，移开即恢复——所以格子里看到的选材就是点下去会编码的那种。
- **按钮悬停预览**：鼠标停在按钮上会在指针右侧画出一块面板（位置和 NEI 自己的悬浮提示一样）——输入格、箭头、输出格，物品和流体都按图标画出来，格子右下角是样板里真正存的数量；内容就是点击后写进样板的东西，超过 9 项输入也不折叠，格子会自己铺开。面板下方是按钮说明（点击作用、Shift 作用、网络里是否已有这条样板），不再单独弹 NEI 的悬浮提示。
- **无线终端也算网络**：身上带着已绑定、有电、且在范围内的无线终端时，不必打开终端界面，编码、取用网络里的空白样板、上传都能找到这个网络；打开任意 AE 终端界面同样有效。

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

NEI 配方页按钮走的是同一条匹配链路，只是入口不同：

1. `NeiPatternEncodeMixin` 在 `GuiRecipe` 上画出按钮、吃掉点击，并把这一页读成「物品/流体槽位 + 配方来源」。
2. 客户端按 8 行一片切包发出（1.7.10 自定义包上限 32 KiB），服务端收齐整条请求才动手。
3. 服务端用临时图案终端调用 AE2 自己的 `PatternEncodingHelper.encode`，成功后才会真正扣掉那张空白样板。
4. 点击默认复用终端的选路逻辑（`Ae2UploadDiscovery` → `PatternTargetSelector` → `PatternTransfer`）写入接收端；按住 Shift 则直接把样板给玩家。两条路都保证样板不会凭空消失。

## 与 Neo ECO AE Extension 共存

两个模组自带同一套终端按钮。检测到 `neoecoae` 时，NEI Pattern 会隐藏自己的两个按钮（网络通道和服务端逻辑仍然注册，不影响其他入口），启动日志会说明这一点。想强制画出来做对比，把配置里的 `forceEnableButtons` 设为 `true`。

## 配置文件

`config/neipattern.cfg`

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `general.forceEnableButtons` | `false` | 装了 neoecoae 时仍绘制上传按钮 |
| `buttons.buttonOffsetX` | `51` | 按钮相对 AE2 编码按钮的水平偏移 |
| `buttons.buttonOffsetY` | `9` | 按钮相对 AE2 编码按钮的垂直偏移 |
| `nei_encode.neiEncodeButton` | `true` | 在 NEI 配方页绘制编码按钮 |
| `nei_encode.neiEncodeSubstitution` | `false` | 编码时写入 AE2 的「可替换材料」标记 |
| `nei_encode.neiEncodePreview` | `true` | 悬停编码按钮时显示即将编码的样板预览 |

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
