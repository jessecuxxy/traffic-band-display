# NOTICE · 第三方组件与权利归属

本项目自有代码以 MIT 发布（见 `LICENSE`）。以下内容不属于本项目作者，版权归各自权利人。

## 1. 小米穿戴 SDK（闭源）

- 文件：`phone/app/libs/xms-wearable-lib_1.4_release.aar`
- 权利人：小米科技 / Xiaomi
- 来源：小米官方 Vela 快应用文档站的「互联互通（interconnect）开发测试示例包」，经 BandPad 项目整理提供
- 用途：让手机端可以编译并与手环 Vela 快应用通信
- 限制：**不得单独抽取、转售或用于商业分发**。正式发布请按小米官方流程自行获取授权。如权利人提出异议，请立即停止使用并删除该文件。

## 2. 小米手环快应用运行环境

- Vela OS / 快应用运行时、AstroBox 等工具版权归小米或对应作者所有，本项目不分发它们。
- `aiot-toolkit` 及其依赖由 npm 获取，遵循各自许可证。

## 3. BandPad

- [fangzhengc/bandpad](https://github.com/fangzhengc/bandpad) 与
  [zwj9527/bandpad-band9](https://github.com/zwj9527/bandpad-band9)
- 版权：Copyright (c) 2026 BandPad contributors
- 许可证：MIT
- 本项目参考并改写了其手机端穿戴桥接流程、Vela 快应用的连接/签名/安装结构；相关版权声明保留在 `LICENSE` 中。

## 4. 高德广播字段的公开研究

以下项目公开了高德车机版广播字段与解析方法，本项目仅参考协议和字段，不包含它们的源码：

- [Maxc100/AutoNavi_Hardware](https://github.com/Maxc100/AutoNavi_Hardware) / [chendbdb/AutoNavi_Hardware](https://github.com/chendbdb/AutoNavi_Hardware)
- [xiaoming-5628/Nav-Link](https://github.com/xiaoming-5628/Nav-Link)
- [UMRisLovely/GreenWave](https://github.com/UMRisLovely/GreenWave)
- [xxzzddxzd/amap_countdown](https://github.com/xxzzddxzd/amap_countdown)

高德地图及相关标识是高德公司的商标；本项目与高德没有官方关联。

## 5. 文档图片

`docs/band-ui-mock.png` 是使用本机 MiSans 字体渲染的界面示意图，不是真机截图。字体版权归小米所有；该图片仅用于说明界面布局。

## 6. 商标

Xiaomi、小米手环、Mi Fitness、OPPO、ColorOS、高德、百度等名称和标识归各自权利人所有。本项目为个人自用改造，与上述公司没有官方关联或背书。

## 许可范围（License scope）

- 本仓库中由 TrafficBand contributors 编写的代码与文档，以根目录 `LICENSE` 的 **MIT License** 发布。
- 下列第三方组件/素材不在此 MIT 许可范围内，版权归各自权利人；使用、修改、再分发前请自行确认授权：
  - 小米 XMS 穿戴 SDK：`phone/app/libs/xms-wearable-lib_1.4_release.aar`。它仅用于本项目的互联功能演示；**不是开源组件**，不得单独抽取、转售或用于商业分发。若需公开/商业分发，请按小米官方流程获取授权；如权利人提出异议，请立即移除该文件并停止使用。
  - BandPad 参考代码及其版权声明（MIT，见上）。
  - 高德地图、小米、OPPO 等品牌与产品标识、界面素材的权利归各自公司所有。
- 本仓库不包含任何签名私钥、keystore、密码或用户个人数据；`dist/` 与 GitHub Release 中的 APK/RPK 为本地测试签名构建产物，不构成官方发布。
