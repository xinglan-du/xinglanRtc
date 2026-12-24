# XinglanRtc WebRTC 客户端接入协议

本说明面向 Android、iOS 和鸿蒙客户端，按服务端提交 `41232e7` 和浏览器 Demo 整理。下文用 WebRTC 通用操作名描述流程，各平台按 SDK 映射。原生客户端尚未联调。

**最小接入路径**是建立 WebSocket、申请端点、应答服务端首份 Offer，再按需发布本地轨道。只接收媒体的客户端也要持续应答后续 Offer。

## 1. 连接与会话

| 项目 | 当前约定 |
| --- | --- |
| 信令 | `ws://<服务器局域网地址>:8080/xinglan`，每条消息使用一个完整的 UTF-8 WebSocket 文本帧，内容为 JSON 对象 |
| 媒体 | 通过 SDP 中的 ICE candidate 连接服务端，示例配置使用 UDP 28889，交由 WebRTC 引擎处理 ICE、DTLS、SRTP 和 SRTCP |
| 会话 | 客户端每条 WebSocket 只申请一次端点，同一个 PeerConnection 同时收发多条轨道，使用 Unified Plan |
| 房间 | 当前所有端点接入同一个默认 Router，自动订阅其他端点的发布流。没有选房、登录、用户名、成员列表或手动订阅消息 |

端口和路径以 [xinglan-rtc.yaml](../xinglan-rtc.yaml) 的 `webrtc.signalingPort`、`signalingPath` 和 `webrtcRtpPort` 为准。真机连接时，WebSocket 主机应指向服务器，服务端 `webrtc.advertisedAddress` 也要填手机可达的地址。手机上的 `127.0.0.1` 指向手机自身。当前明文 WS 示例仅用于可信局域网联调。

## 2. 消息格式

### 2.1 申请端点

WebSocket 打开后，客户端发送以下消息。

```json
{"type":0,"data":{"protocol":"webrtc"}}
```

服务端先返回初始化结果，再单独发送首份 Offer。

```json
{"type":0,"data":{"id":"e1"}}
```

`e1` 代表服务端分配的字符串。原样保存 `data.id`，后续收发 SDP 都使用**本连接自己的端点 ID**，包括接收其他人的媒体时。不能用它标识远端用户。

### 2.2 交换 SDP

以下两个示例分别适用于双向 Offer 和双向 Answer。示例省略了大部分 SDP，不能直接交给 SDK。实际发送时把完整 SDP 作为字符串交给 JSON 序列化器，保留行尾，避免二次转义。

**Offer** 用于服务端初始化、更新订阅，或客户端变更发布。

```json
{
  "type": 1,
  "data": {
    "id": "e1",
    "data": {
      "type": 0,
      "data": {"type": "offer", "sdp": "v=0\r\n...\r\n"}
    }
  }
}
```

**Answer** 由收到 Offer 的一方返回。

```json
{
  "type": 1,
  "data": {
    "id": "e1",
    "data": {
      "type": 1,
      "data": {"type": "answer", "sdp": "v=0\r\n...\r\n"}
    }
  }
}
```

| JSON 路径 | 类型 | 含义 |
| --- | --- | --- |
| `type` | 整数 | 0 初始化，1 端点消息 |
| `data.id` | 字符串 | 初始化响应和端点消息携带的端点 ID |
| `data.data.type` | 整数 | 0 对应 Offer，1 对应 Answer |
| `data.data.data.type` | 字符串 | SDP 类型，固定小写 `offer` 或 `answer` |
| `data.data.data.sdp` | 字符串 | 完整 SDP 原文 |

**兼容说明**　[浏览器 Demo](../html/js/signaling.js) 的 `sendDescription` 对两种描述都发送中间层数字 1。[WebRtcEndpoint](../src/main/java/cn/duxinglan/media/impl/webrtc/endpoint/WebRtcEndpoint.java) 将 0 和 1 交给同一入口，最终根据最内层字符串处理。新客户端按上表保持两层一致。接收时先区分初始化和端点消息，再校验 ID 和描述类型，未知类型不要当成 Answer。

当前没有独立的 ICE candidate、候选收集结束、发布、取消发布或退出消息。Demo 在设置本地描述成功后直接发送 SDP，无需等待候选收集结束。客户端保留 SDP 内的候选，让 SDK 处理连通性检查，无需把本地候选回调封装成自定义消息。

## 3. 从连接到双向通话

以下以 A 发布、B 接收为例。B 已完成自己的初始化。B 发布时交换两端角色，各自继续使用原来的连接和端点 ID。

```mermaid
sequenceDiagram
    participant A as 客户端 A
    participant S as XinglanRtc
    participant B as 客户端 B
    A->>S: 申请 WebRTC 端点
    S->>A: 初始化响应，返回 A 的 ID
    S->>A: 首份 Offer，含占位视频和音频
    A->>S: Answer
    A->>S: Offer，新增 sendonly 音视频轨道
    S->>A: Answer，确认发布协商
    S->>B: Offer，更新 B 的下行媒体行
    B->>S: Answer，确认订阅协商
    A-->>S: 上行媒体
    S-->>B: 下行媒体
```

图中两条连接的协商各自独立。不要依赖跨连接消息的到达顺序，也不要假设音视频一定在同一轮下发。

### 3.1 收到服务端 Offer

1. 准备好 PeerConnection 和远端轨道回调。首轮等待服务端发起，暂缓本地发布请求。
2. 依次等待 `setRemoteDescription(offer)`、`createAnswer()`、`setLocalDescription(answer)` 成功，再发送 Answer。
3. 根据已协商的收发方向和远端 SDP 更新播放器。首份 Offer 的占位媒体行可能触发轨道回调，不能据此认定有人入会。
4. 后续每次服务端更新订阅都重复上述应答流程。即使未开启摄像头和麦克风，也要处理。

### 3.2 发布、暂停与恢复

| 操作 | 客户端处理 |
| --- | --- |
| 首次发布 | 为麦克风、摄像头分别添加方向为 `sendonly` 的 transceiver。保留首轮占位媒体行。可合并为一轮 Offer |
| 切换摄像头 | 优先切换采集源或替换同类轨道。若 SDK 要求重新协商，进入本地 Offer 队列 |
| 临时静音 | 可禁用本地音轨，保留发布关系。协议没有独立的静音状态通知 |
| 撤销发布 | 对对应 sender 执行 `replaceTrack(null)`，将 transceiver 方向改为 `inactive`，重新协商。释放不再使用的采集资源 |
| 恢复发布 | 复用原 transceiver，绑定新轨道，方向恢复为 `sendonly`，重新协商 |
| 屏幕共享 | 使用独立的视频 transceiver，与摄像头分开管理。当前没有标注屏幕来源的专用信令 |

本地协商仅在 `stable` 时启动。依次等待 `createOffer()`、`setLocalDescription(offer)` 成功，再发送 Offer。收到 Answer 后，仅在 `have-local-offer` 状态调用 `setRemoteDescription(answer)`。成功后检查实际接受的媒体方向，再处理排队的变化。SDP 应答完成后仍需通过媒体统计确认收发。

### 3.3 远端轨道与格式

- 按当前连接内的 MID 关联 transceiver 和播放器。参考 [Demo 的轨道同步逻辑](../html/js/ui.js)，检查远端媒体行是否有 `a=msid:` 或 `a=ssrc:`，并确认本地当前方向允许接收、轨道仍有效。重新协商后移除失效画面。没有流对象时也可按 MID 查找 receiver。
- 当前服务端依赖上行 SDP 声明的 SSRC 建立关联。首版建议每条视频轨道先用单路编码，检查发布 Offer 中的 `a=ssrc:`。不要自行生成 SSRC 填入 SDP。
- 保留 SDK 生成的媒体行顺序、MID、BUNDLE、RTCP 复用、ICE 凭据和 DTLS 指纹。编码、PT、RTX 的 `apt` 和扩展 ID 按各端协商结果使用。服务端按兼容格式转发，两端应有共同编码，不能假设服务端会转码。
- 视频方向扩展为 `urn:3gpp:video-orientation`。由 SDK 按协商结果处理旋转，渲染层避免重复旋转。前置摄像头本地预览镜像应与远端显示分开验证。

## 4. 协商冲突、异常与退出

所有 SDP 操作和本地轨道变更放在同一串行队列，每一步等待 SDK 异步回调完成。发出 Offer 后释放队列，让远端消息可以进入，等待 Answer 期间只暂缓下一次本地 Offer。

| 情况 | 建议处理 |
| --- | --- |
| 已发本地 Offer 又收到服务端 Offer | 服务端保留自己的 Offer。客户端取消本轮计时，执行本地 rollback，保留待发布意图，先应答服务端，再按最新状态重新生成 Offer。rollback 仅在本地执行 |
| SDK 无法回滚或描述应用失败 | 关闭旧会话后重新接入，按用户当前意图恢复发布 |
| 未发 Offer 却收到 Answer | 忽略并记录状态，不应用到下一轮 |
| 申请无响应、端点不存在 | 当前没有统一错误响应。设置初始化超时，失败后关闭并重连，避免在原连接重复申请 |
| 本地 Offer 等待 Answer 超时 | Demo 使用 30 秒客户端计时。协议没有协商轮次 ID，超时后关闭重建，避免迟到的 Answer 被用于新一轮 |
| 主动退出、信令断开或网络切换后连接失败 | 关闭 WebSocket 和 PeerConnection，取消定时器，释放采集与渲染资源，清空 ID 和待处理描述。重连时重新申请端点，忽略旧连接回调 |

服务端在 WebSocket 断开时移除对应端点。当前没有断线续接协议。调试日志建议记录方向、消息类型、MID、协商状态和耗时，避免输出完整 SDP 和 ICE 密码。

## 5. 真机联调清单

优先用一台手机和一个 [浏览器 Demo](../html/XingLanRtcDemo.html) 在同一局域网验证，再替换成不同系统的两台手机。

1. **仅接收**　手机不采集媒体，完成首次应答。浏览器开始发布后，手机收到新 Offer，能看到画面并听到声音，没有占位黑屏窗口。
2. **双向通话**　手机发布音视频，双方检查 ICE 状态、协商编码和 PT。用 `getStats()` 确认发送字节、接收字节、解码帧和音频采样持续增加。
3. **方向与生命周期**　切换前后摄像头、横竖屏，分别停止和恢复音视频。确认远端方向正确、没有重复窗口，未操作的轨道持续收发。
4. **并发与重连**　两端同时发布，验证冲突恢复。断开一端后检查另一端画面清理，再重新连接，确认获得新 ID 并恢复双向媒体。

排查时可对照 [信令分发](../src/main/java/cn/duxinglan/media/core/signaling/SignalServer.java)、[服务端 SDP 处理](../src/main/java/cn/duxinglan/media/impl/webrtc/sdp/WebrtcProcessor.java)、[Demo 协商队列](../html/js/peerConnection.js)、[本地轨道管理](../html/js/localMedia.js) 和 [RTP 扩展联调记录](示例/RTP扩展处理.md)。
