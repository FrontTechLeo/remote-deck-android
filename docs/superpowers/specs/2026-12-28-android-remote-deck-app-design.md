# Android 专业远控 App（Remote Deck Android）设计规格说明

日期：2026-12-28  
目标工作目录：`E:\Developments\Experiments\AndroidProjects\remote-deck-android`  
参考来源：`E:\Developments\Experiments\AgentPlugins\Paseo\paseo-remote-deck`（UX 与纯逻辑资产参考，原插件保持独立运行不动）  
技术方案：**方案 A** — 标准 **Apollo**（Windows Host）+ **Artemis**（Moonlight-Android 分支）最小侵入二开，挂载独立 `deck/` 专业控制层模块

---

## 1. 背景与现状瓶颈

现有 Paseo 插件版 `paseo-remote-deck` 在手机竖屏操控模型（上屏下控、拖拽锁、微调、粘滞修饰键、选字面板、中文 IME 组词发送）上已验证有效，但受制于插件架构与传输链路，鼠标操作存在明显卡顿：

1. **画面链路瓶颈**：`paseo-remote-deck/client/use-screen.ts` 通过 `frameRpc` 轮询抓取 JPEG（最快档 `intervalMs: 120`），配合 `helper/windows.cs` 的 GDI `CopyFromScreen` + Base64 编码 + JSON 行协议 + Paseo Relay 往返，实际帧率通常仅 4–8 FPS，延迟 100–300ms+。
2. **输入链路瓶颈**：`paseo-remote-deck/client/input-queue.ts` 在 TCP/Relay 上串行等待 `await inputRpc` 返回后才发下一批事件，高 RTT 下光标呈跳跃式更新。
3. **光标与渲染瓶颈**：缺少低延迟视频硬解和独立高频输入通道，运行在受限的 React Native 插件容器内，无法使用 `MediaCodec` 硬解直渲、120Hz 原生触控采样以及平板外接键鼠直控。

---

## 2. 目标、非目标与已锁定边界

### 目标
- **极致流畅与低占用**：依托 GPU 硬件编码（NVENC / QSV / AMF）+ Android `MediaCodec` 硬件直解 + ENet/UDP 低延迟输入通道，目标局域网稳定 60/120 FPS、网络+解码延迟 `< 20ms`。
- **手机 + 平板全形态适配**：手机竖屏保持“上屏下控”高效工作台；手机横屏与平板横屏默认大屏优先，支持外接蓝牙/USB 键鼠无感直控。
- **继承核心操控体验**：把 `paseo-remote-deck` 验证过的触控板速度曲线、微调模式、拖拽锁、粘滞三态修饰键、`Shift` 选字面板与中文 IME 隔离输入原生化。
- **低维护成本**：Windows 被控端直接使用标准 Apollo，不修改服务端；Android 端最小侵入 Artemis 播放内核。

### 已锁定决策与非目标
- **控制端平台**：Android 为主（手机、平板、折叠屏/DeX）。iOS/桌面客户端不在本期范围内。
- **被控端平台**：纯 Windows（配备现代核显或独显），直接运行标准 **Apollo**（系统服务模式，支持 `SudoVDA` 虚拟显示器、剪贴板同步、UAC/锁屏）。不维护多平台或无显卡软编服务器方案。
- **网络与定位**：自用 / 团队内网（局域网直连或 Tailscale / WireGuard）。不自建公网 P2P 打洞与中继服务。
- **与 Paseo 关系**：**完全独立**。App 自行通过 mDNS 发现或手动填写 IP / Tailscale 地址并 PIN 配对，不依赖 Paseo。
- **开源许可**：遵循上游 Artemis / Moonlight 的 GPL-3.0 协议（自用与内网团队分发）。
- **暂不纳入范围**：文件传输管理器、多用户账号体系、语音聊天、自定义 Apollo 服务端 Fork。

---

## 3. 总体架构与模块边界

### 3.1 端到端数据流

```text
Windows PC（标准 Apollo，系统服务模式）
  ├── DXGI/WGC 抓屏 + NVENC/QSV/AMF 硬编 ──(RTP/UDP H.264/HEVC/AV1)──► Android MediaCodec ──► SurfaceView
  ├── 输入注入（SendInput）               ◄──(ENet/UDP 低延迟通道)──── DeckInput / Artemis NvConnection
  ├── SudoVDA 虚拟显示器（按设备比例协商） ◄──(会话握手参数)─────────── 分形态分辨率偏好
  └── 双向剪贴板同步                      ◄──(Apollo 扩展通道)──────── 粘贴/复制辅助
```

### 3.2 目录与仓库布局（M1 初始化方式）

`E:\Developments\Experiments\AndroidProjects\remote-deck-android` 作为独立 Android 工程根目录，同时承载本设计文档与 Artemis fork 代码。M1 拉取上游源码时，避免对非空目录直接 `git clone`，改为：

```text
git init
git remote add upstream <artemis-repo-url>
git fetch upstream
git checkout -b main upstream/<default-branch>
```

保留 Artemis 既有包结构与构建脚本，仅新增高内聚 `deck/` 源码包（路径按 Artemis Gradle 源码集放置，如 `app/src/main/java/.../deck/`）：

```text
deck/
  core/        # 纯 Kotlin，零 Android UI/SDK 依赖，全量 JVM 单测
    TouchpadMath.kt          # 相对速度曲线、微调系数、浮点余量累积、滚轮累积、分屏比例钳制
    ModifierStateMachine.kt  # OFF / ONESHOT / LOCKED 三态修饰键状态机
    HeldTracker.kt           # 按住的鼠标键/修饰键/普通键追踪与安全 releaseAll
    KeyMap.kt                # PC 键位、编辑键、F1–F12、常用组合键映射与分组
  input/       # 原生触控与外设采集
    TrackpadController.kt    # 120Hz 触控板手势状态机（消费 MotionEvent historical samples）
    HardwareInputHandler.kt  # 外接键鼠直控（Hover / 右键 / 滚轮 / Pointer Capture / 物理快捷键）
    StylusHandler.kt         # 手写笔轻量映射（TOOL_TYPE_STYLUS → 绝对移动/点击/侧键右键）
  ui/          # Jetpack Compose / 原生 View 自适应界面层
    PhonePortraitDeck.kt     # 手机竖屏：上屏下控工作台
    LandscapeOverlayDeck.kt  # 手机横屏：全屏 + 贴边可折叠胶囊
    TabletAdaptiveDeck.kt    # 平板/折叠屏展开：纯净大屏 + 可折叠工具栏 + 外设无感接管
    components/
      ControlBar.kt          # 鼠标常驻排 + 粘滞修饰键条
      SelectionPanel.kt      # 文字选中专攻面板
      KeyPanel.kt            # 系统/终端/F1–F12 按键面板
      TextInputPanel.kt      # 中文/语音 IME 多行发送面板（会话内存历史最多 8 条）
      ViewportOverlay.kt     # 本地缩放/平移手势容器与状态微角标
  bridge/      # 唯一接触 Artemis 内核的薄适配层
    DeckSessionBridge.kt     # 解耦契约接口
    ArtemisDeckAdapter.kt    # 调用 NvConnection / moonlight-common-c / Apollo 扩展的实现
```

### 3.3 核心解耦契约：`DeckSessionBridge`

`deck/core`、`deck/input` 与 `deck/ui` 仅依赖 `DeckSessionBridge`，不直接引用 `NvConnection`、`Game` Activity 或 JNI 符号。

- **指令方向（Deck → Artemis）**：
  - `moveRelative(dx: Float, dy: Float)`（内部维护亚像素余量，发出整数相对位移）
  - `moveAbsolute(nx: Float, ny: Float)`（0..1 归一化坐标）
  - `mouseButton(button: MouseButton, down: Boolean)`
  - `scroll(dx: Float, dy: Float)`（走高分辨率滚轮协议并做亚像素累积）
  - `keyEvent(keyCode: Int, down: Boolean)`
  - `typeUtf8(text: String)`（优先走协议 `LiSendUtf8TextEvent`）
  - `pasteText(text: String)`（Apollo 剪贴板同步 + `Ctrl+V`）
  - `syncClipboardFromHost()`
  - `releaseAllHeld()`（逆序释放 `HeldTracker` 中所有按住状态）
  - `updateViewport(scale: Float, panX: Float, panY: Float)`
  - `setCursorMode(mode: CursorMode)`（远端画面光标 / 本地跟随光标切换）
  - `disconnect()`
- **状态方向（Artemis → Deck，以不可变 `DeckSessionState` 暴露）**：
  - 连接状态（connecting / streaming / reconnecting / disconnected）
  - 视频分辨率、FPS、RTT（ms）、解码耗时（ms）
  - 当前光标模式、虚拟屏/显示器信息、剪贴板可用性
  - 当前外设状态（是否连接物理键盘/鼠标）

---

## 4. 鼠标、光标、手势与输入链路设计

### 4.1 三层性能提速
1. **120Hz 原生触控采集**：在 `View.onTouchEvent` 中读取 `MotionEvent` 历史采样点（`historySize` / `getHistoricalX` / `getHistoricalY`），避免桥接层与定时器引入的抖动。
2. **UDP/ENet 直发无阻塞**：调用 `moonlight-common-c` 相对/绝对鼠标事件直发 Apollo，取消原插件串行等待 RPC 往返的队列阻塞。
3. **硬解直渲 + 本地容器缩放**：60/120 FPS 原屏/高清视频流放大至 2x–4x 时，直接在父容器对 `SurfaceView` 做本地 GPU 缩放平移，不再需要原插件回源请求 ROI 截帧。优先保留 `SurfaceView`（零拷贝低延迟低功耗），仅在具体机型出现裁剪兼容问题时提供回退 `TextureView` 的调试选项。

### 4.2 三种鼠标模式
- **相对触控板（手机竖屏默认）**：
  - 单指滑动 → `moveRelative`，速度曲线复用 `TouchpadMath`：默认 `medium` 下从触控板左缘滑到右缘（~90% 宽度）约跨越整屏宽度；慢速约 `0.46x` 保证精确，快速加速上限 `1.55x`。支持 `slow (0.6x) / medium (1.0x) / fast (1.45x) / turbo (2.0x)` 四档灵敏度。
  - **微调模式（`🎯`）**：线性稳速（约全幅增益的 `0.14x`，钳制在合理舒适区间），叠加亚像素余量累积，确保慢速微拖不丢像素。
  - 单指轻点 → 左键单击；快速双击 → 左键双击。
  - **双击第二下按住拖动** → 自动进入左键拖拽，松手自动抬起。
  - **拖拽锁** → 常驻按钮锁住左键 `down`，支持多次抬手连续滑动选字或拖窗。
  - 双指轻点 → 右键单击；双指滑动 → 上下/左右平滑滚轮。
- **直触模式（无外设平板/大按钮场景）**：
  - 单指指哪点哪 → `moveAbsolute`；双指捏合缩放与平移本地视图，与单指点击解耦。
- **外接物理键鼠（平板接外设自动激活）**：
  - 支持 Pointer Capture、悬停 Hover、右键、物理滚轮、物理组合键直通。

### 4.3 光标策略
- 默认使用 **60/120 FPS 画面内嵌远端光标**，延迟低且位置与画面严格对齐。
- 保留 Artemis 既有的**「远端光标 / 本地光标」快捷切换**，防止虚拟屏/特定应用下出现光标丢失或双光标。

### 4.4 滚轮、粘滞修饰键与中文 IME 输入
- **高分辨率平滑滚轮**：双指滑动与右侧垂直/底部横向滚轮滑条统一走 `LiSendHighResScrollEvent` / `LiSendHighResHScrollEvent`，叠加亚像素余量累积与「自然 / 传统滚动」开关。
- **粘滞修饰键三态机（`Ctrl / Alt / Shift / Win`）**：
  - `OFF → ONESHOT → LOCKED → OFF`。
  - `ONESHOT` 在下一次普通按键或鼠标点击后自动释放；`LOCKED` 持续向主机维持按键按下直到手动取消或触发 `releaseAll()`。
- **中文与语音输入法（IME 隔离）**：
  - 独立「输入」面板使用原生 `EditText` 完整承载组词过程，点击发送后才下发，杜绝拼音字母乱飞。
  - **发送模式**：默认「UTF-8 直输」（走 `LiSendUtf8TextEvent`，适合短文本、密码框、终端，不污染剪贴板）；提供一键切换「剪贴板粘贴」（走 Apollo 剪贴板同步 + `Ctrl+V`，适合长段中文/多行代码）。
  - 可选附加回车、发送后清空；保留当前会话最近 8 条发送历史（严格仅内存保存，退出会话即清空，不落盘）。

---

## 5. 手机与平板自适应布局设计

按 Android `WindowSizeClass` + 方向 + 外设连接状态自动切换，不写死具体机型，兼容折叠屏、分屏与 DeX 模式。

| 形态 | 判定条件 | 布局 | 默认操控模式 |
| :--- | :--- | :--- | :--- |
| **手机竖屏** | Compact + Portrait | **上屏下控工作台** | 相对触控板 + 底部四 Tab |
| **手机横屏** | Compact/Medium Height + Landscape | **全屏画面 + 贴边可折叠悬浮胶囊**（按需展开触控板/键条/输入浮窗） | 相对触控板或直触 |
| **平板 / 折叠屏展开** | Expanded（或较大 Medium 横屏） | **纯净大屏优先 + 边缘可折叠工具条** | 有外接键鼠自动直控；无外设支持直触/触控板切换 |

### 5.1 手机竖屏「上屏下控」结构
1. **精简顶栏（~40dp）**：主机名、RTT/FPS 角标、模式切换（`触控 / 直触`）、本地缩放（`1x / 2x / 3x / 4x`）、更多菜单（虚拟屏/显示器、光标模式、灵敏度、清晰度、`releaseAll`、断开）。
2. **顶部实时画面**：默认占可用高度 40%，带可拖动分隔条在 **24%–68%** 间调节（复用 `clampSplitRatio`）。软键盘弹出时监听 `WindowInsets.ime()` 自动压缩保留最小可见高度（如 `140dp`），确保打字可见 PC 输入框。
3. **鼠标常驻排（~42dp）**：`左键 | 拖拽锁 | 中键 | 右键 | 🎯 微调`。
4. **粘滞修饰键条（~36dp，横向可滚）**：`Ctrl · Alt · Shift · Win · Esc · Tab · ⌫ · ⏎`。
5. **底部四 Tab**：
   - `触控`：大面积相对触控板 + 右侧独立垂直滚轮条 + 可展开底部横向滚轮条。
   - `选择`：`Shift 选字锁`、支持长按连发大尺寸方向键、`按词 ←/→`、`Home/End/PgUp/PgDn`、`双击选词 / 三击选行`、全选/复制/剪切/粘贴/撤销/重做、像素微移按钮。
   - `按键`：常用系统快捷键（`Alt+Tab`、`Win+D`、`Win+V`、`Ctrl+Shift+Esc` 等）、编辑/导航键、终端常用键、`F1–F12`、一键`释放卡键`。
   - `输入`：中文/语音 IME 多行输入框、直输/粘贴切换、+回车、内存历史（8 条）。

### 5.2 平板外设与 Apollo 虚拟显示器联动
- **外接键鼠自动接管**：通过 `InputManager.InputDeviceListener` 监听蓝牙/USB 键鼠接入；接入时自动收起多余虚拟控件进入纯净全屏直控，断开后恢复触控布局。
- **手写笔轻支持**：`TOOL_TYPE_STYLUS` 自动映射绝对光标与左键点击，笔侧键映射右键。
- **分形态分辨率记忆**：分别保存「手机竖屏」与「平板横屏」的首选流分辨率/帧率（例如手机竖屏可选适中分辨率配合 PC 高 DPI 让字更大；平板直接请求接近原生分辨率/比例 @ 60/120Hz，实现零黑边大屏体验）。

---

## 6. 资产迁移对照

| `paseo-remote-deck` 现有资产 | 处理方式 |
| :--- | :--- |
| `client/touchpad-math.ts`（除 `computeRoiCrop` 等 ROI 专属函数） | 迁移为 `deck/core/TouchpadMath.kt` |
| `client/modifier-state.ts` | 迁移为 `deck/core/ModifierStateMachine.kt` |
| `server/held.ts` | 迁移为 `deck/core/HeldTracker.kt`（客户端本地维护按住状态） |
| `client/keys.ts`（快捷组合与功能键分类） | 迁移为 `deck/core/KeyMap.kt` |
| `scripts/*-check.mjs` 中对应纯逻辑断言 | 等价迁移为 JUnit JVM 单测 |
| `paseo-remote-deck` 插件仓库 | 保留不动，继续作为 Paseo 内置备用远控 |
| `helper/windows.cs`、`windows-service.cs`、`use-screen.ts`、`input-queue.ts`、`frame-image.tsx` | 废弃不迁（由 Apollo + Artemis 原生硬编硬解、ENet 通道与系统服务替代） |

---

## 7. 异常处理与边界兜底

1. **防卡键与安全释放**：在 Activity `onPause` / `onStop`、屏幕旋转或折叠重建、切换操控模式、断连以及用户主动点击断开时，`HeldTracker` 统一逆序发送所有按住按键、修饰键（含 `LOCKED`）和鼠标按钮（含`拖拽锁`）的抬起事件。
2. **重连状态复位**：断线重连完成后清空本地粘滞修饰键、拖拽锁和亚像素余量缓存，确保与主机状态严格一致。
3. **IME 与剪贴板降级**：`LiSendUtf8TextEvent` 遇异常或超长多行文本时，界面提供一键回退到「剪贴板粘贴发送」；内存历史在退出会话时清空。
4. **硬解兼容性兜底**：保留 Artemis 原有编解码器（H.264 / HEVC / AV1）与帧节奏设置入口；遇个别老旧 Android 机型花屏/绿屏时支持一键回退 H.264。
5. **UAC / 锁屏提示**：当主机 Apollo 以非系统服务模式运行导致 UAC/锁屏画面不可控时，在帮助/连接提示中明确引导开启 Apollo 系统服务模式。

---

## 8. 测试与验收标准

### 自动化测试
- **纯 JVM 单测（`deck/core/`）**：覆盖速度曲线、四档灵敏度、微调线性稳速、亚像素余量累积、滚轮方向/微滚、分屏比例钳制、修饰键三态流转与 `consumeOneShot`、按住集合逆序释放。
- **Fake Bridge 单元测试（`deck/input/`）**：以内存假实现替换 `DeckSessionBridge`，验证单击、双击、双击按住拖动、双指轻点右键、双指滑动滚轮、拖拽锁以及切后台释放的事件序列。

### 真机基准验收（Windows Apollo + Android 手机 + Android 平板）
- **性能基线**：局域网 Wi-Fi 5/6 下稳定 **60 FPS+**（高刷设备可达 120 FPS），解码 + 网络 RTT 显著低于原插件（目标 **< 20ms**）。
- **核心操作闭环**：快速划动跨屏自然、微调精准命中窗口关闭按钮、双击按住拖选文字、拖拽锁多次抬手选字、`Shift+方向键` 长按连发选字、中文/语音 IME 组词后发送不漏拼音、平板接入蓝牙键鼠自动切换纯净全屏、切后台/断连/旋转无卡键。

---

## 9. 分阶段里程碑

| 阶段 | 内容 | 完成标志 |
| :--- | :--- | :--- |
| **M1 底座跑通** | 初始化目录并接入 Artemis 上游源码；编译安装 APK 连上本机 Windows Apollo；实测 60/120 FPS 延迟基线；定死 `DeckSessionBridge` 与 `ArtemisDeckAdapter` | 真机连 Apollo 丝滑控鼠基线通过 |
| **M2 手机竖屏 MVP** | 迁移 `deck/core/` 及 JUnit 单测；实现 `TrackpadController` 与 `PhonePortraitDeck`（上屏下控、微调、拖拽锁、滚轮条、粘滞键条、中文 IME 输入） | 手机竖屏日常办公远控顺畅可用 |
| **M3 完整面板与平板自适应** | 补齐 `选择` / `按键` 面板、`LandscapeOverlayDeck`、`TabletAdaptiveDeck`（可折叠工具条 + 外接键鼠无感接管 + 手写笔轻映射）、分形态虚拟屏分辨率记忆 | 手机横竖屏 + 平板接/不接键鼠全部闭环 |
| **M4 精修收口** | 隐藏无关游戏手柄界面、独立应用名/图标/包名、弱网提示与多机型硬解回归 | 团队内网可正式分发 APK |
