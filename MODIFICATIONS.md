# 本仓库与上游 RikkaHub 的差异

本仓库是 [RikkaHub](https://github.com/rikkahub/rikkahub) **3.4.1** 的个人修改版（mod），
在上游源码基础上增加了两类功能：

1. **液态玻璃气泡**：聊天回复气泡可以使用真实的背景折射玻璃效果
2. **中转站用量**：新增 New API 中转站额度页，按站点显示余额、花费、调用次数

除上述功能外，其余代码、资源和行为都来自上游 3.4.1。

- 上游项目：https://github.com/rikkahub/rikkahub
- 上游版本：`3.4.1`（commit `52656fa1ff48e21381214b8e43e760e5a53d446d`）
- 许可证：**AGPL-3.0**，与上游一致，见 [LICENSE](LICENSE)

> 本仓库的历史经过压平：`baseline: RikkaHub master 3.3.1` 一个提交承载上游快照，
> 之后是 3.3.3、3.4.1 两次上游更新和本修改版的提交。没有保留上游的逐条提交记录。

---

## 1. 液态玻璃气泡

### 效果

助手回复气泡和用户气泡都可以开启“液态玻璃”，气泡背景不是简单的模糊蒙层，
而是对**整页聊天背景**做真实采样，再按气泡形状做边缘折射、色散和高光。

开启路径：

```
设置 → 偏好设置 → UI Preferences → Liquid glass bubbles
```

设置页的实时预览：

![Liquid glass preview](docs/screenshots/liquid-glass-preview.png)

开启后同页会出现实时预览气泡，下面 10 个参数可以边拖边看：

| 参数 | 作用 | 对应实现 |
| --- | --- | --- |
| 折射强度 | 边缘弯折幅度 | `lens(refractionHeight)` |
| 曲率 | 折射过渡范围 | `lens(refractionAmount)` |
| 色散 | 边缘彩色分离 | `lens(chromaticAberration)` |
| 边缘高光 | 高光带宽度 | `Highlight(width)` |
| 高光强度 | 高光透明度 | `Highlight(alpha)` |
| 高光聚焦 | 高光锐利程度 | `Highlight(blurRadius)` |
| 背景模糊 | 背景虚化半径 | `blur(radius)` |
| 饱和度 | 背景饱和度 | `colorControls(saturation)` |
| 对比度 | 背景对比度 | `colorControls(contrast)` |
| 玻璃色调 | 表面叠加色透明度 | `onDrawSurface` |

### 实现

依赖 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 的 `io.github.kyant0:backdrop:2.0.0`。

与“假玻璃”的关键区别：`drawBackdrop` 采样的是**另一层节点的内容**，
所以气泡会跟随聊天背景的滚动和位置变化，而不是固定裁一块图。

- `ui/components/message/LiquidGlassBubble.kt`
  - `LocalLayerBackdrop`：把聊天背景层传给所有气泡
  - `LiquidGlassBubbleBackground`：`drawBackdrop` + `colorControls` + `blur` + `lens` + `Highlight`
  - `shape` / `effects` / `highlight` / `onDrawSurface` 全部 `remember`，
    避免普通重组让 Backdrop 重新录制背景
- `ui/pages/chat/ChatPage.kt`
  - `rememberLayerBackdrop()`，在 `AssistantBackground` 上挂 `.layerBackdrop(...)`
  - 抽屉打开/关闭动画期间暂停录制，并把 `LocalLayerBackdrop` 置空
- `ui/components/message/ChatMessage.kt`
  - `glassEnabled = enableLiquidGlassBubble && backdrop != null`
- `ui/pages/setting/SettingPreferencesUIPage.kt`

### 已知问题（**尚未修复**）

- 快速上下滚动时，气泡内部的背景会出现轻微“颤动”；偶尔有某条回复临时退回纯色气泡。
  初步定位为 Backdrop 在滚动帧上的坐标重采样与 `layerCoordinates` 偶发不可用，
  尚未确认根因，也没有修复。详见仓库 issue。
- 需要 Android 13+ 才有完整的 RuntimeShader 折射；低版本会退回较弱的实现。
- 纯色背景没有可折射的内容，看起来会接近透明玻璃，属于预期行为。

---

## 2. 中转站用量（New API）

### 入口

```
设置 → 统计 → 中转站额度
```

### 能做什么

- 按 **New API** 站点的 `/api/user/self` 和 `/api/data/self` 读余额、累计花费、调用次数
- 时间范围：今天 / 近 7 天 / 本月 / 全部
- 排序指标：花费 / 调用次数 / 次均花费
- 汇总卡（总花费、总调用、总余额、已接入站点数）+ 站点排行
- 一次登录所有站点：一套 New API 用户名密码，逐站换取 `access_token`，到期自动续
- 单站可覆盖账号密码；也可以直接填系统访问令牌 + 用户 ID
- 人民币换算系数（`quota_per_unit` / 汇率 / 自定义倍率）
- **近 7 天每日条形图**：默认选中昨天，点某一天看当天总花费/调用和各站点明细
- 官方 API 域名（Gemini、DeepSeek、火山、智谱、302.AI、xAI、AiHubMix、APIMart、SiliconFlow 等）
  不会混进额度列表；自定义中转站即使接口不兼容也会保留卡片并显示具体原因

### 实现

- `data/ai/quota/NewApiQuotaClient.kt`
  - `/api/status`（判断是否标准 New API、读 `quota_per_unit` / `quota_display_type` / `password_login_enabled`）
  - `/api/user/login`（换 `access_token`）
  - `/api/user/self`（余额）
  - `/api/data/self`（按时间范围的用量，按 `created_at` 聚合成自然日）
  - 额度接口使用独立 45s `callTimeout`
- `data/repository/QuotaSiteConfigStore.kt`、`QuotaHistoryStore.kt`
- `data/ai/quota/NewApiBillingService.kt`
- `ui/pages/quota/QuotaPage.kt`、`QuotaVM.kt`
- `ui/pages/stats/` 里也有一个简版余额/花费卡片

### 适用范围

只支持**标准 New API 面板**。自建或魔改的中转站（例如登录接口是 FastAPI 风格、
`/api/status` 直接 404 的站）无法查询额度，页面会显示“不是 New API 站点，无法查询额度”。
需要支持这类站点只能单独写适配器。

---

## 3. 其他较小改动

- 助手回复的头像下方显示提供商名 / 模型名
- 移除抽屉底部上游已废弃的菜单按钮
- 统计页增加今天维度、按模型下钻、按提供商排行

---

## 4. 构建

环境与上游一致（JDK 17、Android SDK 37、NDK）。本仓库为了能在没有完整原生工具链的机器上构建，
额外提交了上游 Release APK 里的预编译产物：

- `terminal/src/main/jniLibs/arm64-v8a/libtermux.so`
- `workspace/src/main/jniLibs/arm64-v8a/*.so`
- `web/src/main/resources/static/`（web-ui 构建产物，3.4.1 由 `web-ui/` 源码用 pnpm 重新构建）

因此可以用跳过原生与前端构建的参数直接出包（更新 web-ui 时需去掉 `-PskipWebUi=true`，先 `cd web-ui && pnpm install && pnpm run build`）：

```bash
./gradlew :app:assembleGithubRelease \
  -PskipWebUi=true -PskipNative=true
```

签名从 `local.properties` 读取（`storeFile` / `storePassword` / `keyAlias` / `keyPassword`），
仓库里不包含任何密钥。

```properties
# local.properties
storeFile=../your.keystore
storePassword=******
keyAlias=******
keyPassword=******
```

---

## 5. 说明

- 这是一个**个人修改版**，不保证与上游功能同步，也不提供官方支持
- 遇到与本修改无关的问题，请到上游仓库反馈
- 本项目同样以 AGPL-3.0 发布；如果你分发本项目的修改版，需要一并提供源码
