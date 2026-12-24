⚠️ IMPORTANT LEGAL NOTICE / 重要法律声明

【中文】

1. 本仓库不接受任何形式的 Pull Request（PR）。
   所有提交的 PR 将不经审查直接关闭，亦不会被合并或讨论。

2. 未经版权所有者明确的书面授权，
   严禁以任何形式对本项目进行商业使用。

3. 商业使用包括但不限于：
    - 将本项目或其衍生作品用于任何盈利性活动；
    - 在企业、机构、组织或商业环境中使用（包括内部系统、测试、PoC、演示）；
    - 用于收费产品、订阅服务、SaaS 服务或技术解决方案；
    - 提供任何基于本项目的收费部署、运维、咨询或技术支持服务；
    - 任何直接或间接产生经济收益的行为。

4. 本项目仅供个人学习与研究使用，
   不构成开源软件（不符合 OSI 开源定义）。

5. 本声明仅为摘要说明，
   **完整且具有法律效力的许可条款请以项目根目录中的 LICENSE 文件为准。**

任何违反上述声明或 LICENSE 条款的行为，
均构成侵权，版权所有者保留依法追究法律责任的权利。

------------------------------------------------------------

【English】

1. This repository does NOT accept any form of Pull Requests (PRs).
   All submitted PRs will be closed immediately without review.

2. Commercial use of this project in any form is strictly prohibited
   unless explicitly authorized in writing by the copyright holder.

3. Commercial use includes, but is not limited to:
    - Using this project or derivative works for any profit-oriented activity;
    - Use within any corporate, institutional, organizational, or business environment
      (including internal systems, testing, proof-of-concept, or demonstrations);
    - Use in paid products, subscription-based services, SaaS offerings, or solutions;
    - Charging fees for deployment, operation, maintenance, consulting, or technical support;
    - Any activity that directly or indirectly generates economic benefit.

4. This project is published for personal learning and research purposes only
   and is NOT open source under the OSI definition.

5. This notice is provided for summary purposes only.
   **The complete and legally binding terms are defined in the LICENSE file
   located in the root directory of this repository.**

Any violation of this notice or the LICENSE terms
constitutes infringement. The copyright holder reserves
all rights to pursue legal remedies.

## 项目目标

将 XinglanRtc 做成一个支持多协议的多人通话软件，让浏览器端的 WebRTC 用户和 IP 电话用户能够加入同一场通话。服务端负责会话管理和媒体转发，以 RTP 承载媒体，以 RTCP 传递收发统计和反馈，并逐步实现 WebRTC 与基于 SIP 的 IP 电话互通。

### 多协议媒体架构

**第一阶段优先支持 WebRTC**。先跑通并完善 WebRTC 端点之间的发布、订阅和媒体转发。现阶段允许保留 WebRTC 专用的固定配置和类型判断，等接入第二种协议时再根据实际需求提取通用逻辑。

下图展示多协议架构的目标。每种外部协议各自实现入站和出站处理器。入站侧通过生产者（`Producer`）发布媒体，出站侧通过消费者（`Consumer`）订阅媒体。两者使用统一的内部媒体协议，使同一条发布流可以供不同协议的订阅端消费。

```text
   WebRTC            SIP/RTP           其他协议
     │                  │                  │
     ▼                  ▼                  ▼
 入站处理器         入站处理器         入站处理器
     │                  │                  │
     ▼                  ▼                  ▼
  Producer           Producer           Producer
     │                  │                  │
     └──────────────────┼──────────────────┘
                        │
                 统一的内部媒体协议
                        │
                    Router 路由
                        │
     ┌──────────────────┼──────────────────┐
     ▼                  ▼                  ▼
  Consumer           Consumer           Consumer
     │                  │                  │
     ▼                  ▼                  ▼
 出站处理器         出站处理器         出站处理器
     │                  │                  │
     ▼                  ▼                  ▼
   WebRTC            SIP/RTP           其他协议
```

房间管理成员，Router 建立和解除发布与订阅的绑定。绑定完成后，生产者按内部协议投递媒体，消费者也可以沿绑定向源端请求关键帧。内部协议约定如何表示轨道、编码格式、媒体数据、时钟和反馈。各端的信令、协商状态及报文编号由各自的协议实现负责。

例如，WebRTC 发布端用 PT 96 发送 VP8，某个订阅端为兼容的 VP8 格式协商了 PT 120。入站侧根据源端协商识别格式，出站侧按该订阅端的协商写入 PT 120。其他订阅端可以使用各自的编号。这样的映射保留原编码，不提供音视频转码。

目前，`DefaultRouter` 已通过 `MediaStream`、`MediaSinkFactory` 和 `MediaSink` 组织绑定。订阅创建、源格式更新和时钟传递仍依赖 WebRTC 实现。SIP/RTP 和其他协议的接入属于后续阶段。

### 近期目标

以局域网内的部署与联调为验证范围，不安排公网服务器部署或外网连通性验证。

1. 扩展媒体轨道管理与重新协商，支持动态添加、移除和替换音视频轨道，以及摄像头切换、屏幕共享和暂停、恢复发布。
   - 按 MID 管理轨道状态，根据新一轮协商结果更新或移除发布流、订阅和路由绑定。
   - 完善摄像头、麦克风切换的旧轨道释放和失败清理。
   - 区分静音、暂停与停止发布，补齐恢复发布和订阅端界面清理。
   - 统一协商调度，处理双方同时发送 Offer、连续操作及协商失败。
   - Demo 已支持摄像头与屏幕同时发布，同机双 Chrome 已验证反复启停共享和关闭共享标签页。
   - 在局域网内验证反复添加、替换、停止和恢复，核对资源数量及其他媒体流的连续性。
2. 完善 WebRTC 的 RTP 头扩展（SDP `extmap`）支持，按以下协议逐项实现和验证。
   - 入站校验与出站生成已拆分为独立处理器，按扩展类型注册，接入方式见 [RTP 扩展处理器](doc/示例/RTP扩展处理.md)。
   - **当前进度**：已实现媒体级 `extmap` 方向和参数解析、下行 MID 生成、已知 SSRC 的 MID 一致性校验，以及按协商结果选择扩展格式。已完成同机双 Chrome 音视频及停止、恢复联调，并修复重新协商误重建其他发布轨道的问题；可见 Chrome 复验确认未操作轨道的 SSRC 和统计保持连续。结果、步骤与边界见 [MID 扩展联调](doc/示例/MID扩展联调.md)。
   - **基础格式与协商：[RFC 8285](https://www.rfc-editor.org/rfc/rfc8285.html)**。第 4 节定义 one-byte、two-byte 报文格式，第 5～7 节定义 `extmap`、`extmap-allow-mixed` 和 Offer/Answer 协商。支持 `a=extmap:<id>[/<direction>] <URI> [attributes]`，区分扩展 ID、方向、URI 和附加参数；ID 按各端协商结果映射，不作为全局固定编号。one-byte 元素 ID 为 `1–14`、数据长度为 `1–16` 字节，two-byte 元素 ID 为 `1–255`、数据长度为 `0–255` 字节。按协商结果决定是否允许在同一 RTP 流内混用两种格式；重新协商时替换旧映射，停止发送未确认或已移除的扩展。
   - **媒体行标识 MID：[RFC 8843 第 15 节](https://www.rfc-editor.org/rfc/rfc8843.html#section-15)**，使用 [RFC 7941](https://www.rfc-editor.org/rfc/rfc7941.html) 的 SDES 头扩展机制。URI 为 `urn:ietf:params:rtp-hdrext:sdes:mid`，用于将 BUNDLE 中的 RTP 流关联到 SDP 媒体行。接收时结合 SSRC 建立关联，发送时生成订阅端对应的 MID，并使用订阅端确认的扩展 ID。
   - **音频电平：[RFC 6464](https://www.rfc-editor.org/rfc/rfc6464.html)**。URI 为 `urn:ietf:params:rtp-hdrext:ssrc-audio-level`，数据包含语音活动位和 7 位音频电平，电平以负 dBov 表示。已实现按 URI 协商、单字节长度校验和按下行 ID 原样转发。服务端忽略附加参数，不分析人声或音量。联调记录见 [RTP 扩展处理器](doc/示例/RTP扩展处理.md#音频电平)。
   - **视频方向 CVO：3GPP TS 26.114**。URI 为 `urn:3gpp:video-orientation`，定义参见 [libwebrtc 引用的规范](https://webrtc.googlesource.com/src/+/refs/heads/main/api/rtp_parameters.h)。已实现[单字节长度校验与下行 ID 映射](doc/示例/RTP扩展处理.md#视频方向)，原样保留摄像头朝向、翻转和旋转信息。同机双 Chrome 抓包确认上行 ID 14 映射为下行 ID 4，停止并恢复发布后仍使用下行 ID 4。待真机验证横竖屏切换。
   - **发送时间偏移 toffset：[RFC 5450](https://www.rfc-editor.org/rfc/rfc5450.html)**。URI 为 `urn:ietf:params:rtp-hdrext:toffset`，携带以 RTP 时钟为单位的有符号 24 位发送时间偏移。已按最近一次源 SR 到达时刻和下行时钟频率估算偏移，详见[发送时间扩展](doc/示例/RTP扩展处理.md#发送时间扩展)。
   - **绝对发送时间 abs-send-time：[WebRTC 扩展说明](https://webrtc.googlesource.com/src/+/main/docs/native-code/rtp-hdrext/abs-send-time/README.md)**。URI 为 `http://www.webrtc.org/experiments/rtp-hdrext/abs-send-time`，属于 WebRTC 扩展定义，数据为 24 位、6.18 定点秒数，每 64 秒回绕。已在音视频下行封包时按服务器时间重新生成，同机双 Chrome 抓包已验证音视频时间字段及 64 秒回绕。
   - **传输序号与拥塞反馈 TWCC：[draft-holmer-rmcat-transport-wide-cc-extensions](https://datatracker.ietf.org/doc/html/draft-holmer-rmcat-transport-wide-cc-extensions) 及 [WebRTC transport-wide-cc-02 定义](https://webrtc.googlesource.com/src/+/refs/heads/main/docs/native-code/rtp-hdrext/transport-wide-cc-02/README.md)**。分别识别 URI `http://www.ietf.org/id/draft-holmer-rmcat-transport-wide-cc-extensions-01` 和 `http://www.webrtc.org/experiments/rtp-hdrext/transport-wide-cc-02`，按实际协商版本处理。为每条下行传输的音视频包统一分配 16 位传输序号，维护发送记录并关联 RTCP Transport Feedback；不能直接透传源端序号，也不能仅添加 `extmap` 就宣称具备拥塞控制。
   - **媒体流标识 RID 与修复媒体流标识 Repaired RID：[RFC 8852](https://www.rfc-editor.org/rfc/rfc8852.html)**。URI 分别为 `urn:ietf:params:rtp-hdrext:sdes:rtp-stream-id` 和 `urn:ietf:params:rtp-hdrext:sdes:repaired-rtp-stream-id`；配合 [RFC 8851](https://www.rfc-editor.org/rfc/rfc8851.html) 的 SDP `rid` 和 [RFC 8853](https://www.rfc-editor.org/rfc/rfc8853.html) 的 `simulcast` 协商，建立编码媒体流、主媒体流与修复媒体流的对应关系。下行按订阅端的标识与选择结果生成或映射，完整分层选择与转发结合中期目标实现。
   - **验证范围**：在局域网内核对上下行 SDP、扩展 URI/ID、实际 RTP 字段和浏览器统计，覆盖扩展被拒绝、ID 不同、方向受限、重新协商移除及 one-byte/two-byte 格式；先完成 MID、音频电平和视频方向，再逐步接入时间、拥塞反馈和分层流标识。

3. **重新梳理现有代码**。沿 SDP 协商、Producer 发布、Consumer 订阅和 RTP 转发流程，明确各层职责，检查编码兼容性判断是否重复、重新协商时映射的更新顺序，以及异步转发和会话关闭时的 `ByteBuf` 所有权与释放路径。

### 中期目标

在近期目标基础上，逐步完善 WebRTC 网络连通、编码协商和多种媒体传输能力。

- 完善 ICE 连接能力，逐步支持 Trickle ICE、ICE Restart，以及使用 STUN/TURN 的公网和受限网络接入场景。
- 扩展音视频编码与 RTP 头扩展的协商和转发，按各端实际协商结果处理编码参数、Payload Type、RTX 关联和扩展 ID，提升浏览器兼容性。
- 逐步支持 Simulcast 和 SVC，识别不同编码层，并支持订阅端按需选择空间层和时间层，为后续自适应转发提供基础。
- 增加基于 SCTP 的 WebRTC DataChannel 支持，逐步覆盖可靠、有序及部分可靠的数据传输场景。
- 扩展 Demo 和联调文档，结合浏览器 `getStats()` 验证新增特性，覆盖多轨道、重新协商、网络切换和主流浏览器互通场景。

### 远期目标

- 完善多人房间模型，支持房间隔离、明确的发布与订阅，以及成员进出和媒体流的生命周期管理。
- 完善 WebRTC 的 RTCP 反馈与弱网处理，逐步支持丢包反馈、重传和拥塞控制。
- 接入 SIP 信令和 RTP/RTCP 媒体路径，先验证 IP 电话与浏览器之间的双向语音通话。

### 未来目标

- 支持 WebRTC 和 SIP 终端混合加入同一场多人通话，浏览器可收发音视频，IP 电话可参与语音通话。
- 根据各终端协商的媒体能力处理转发、混音和必要的转码，并支持后续接入其他通话协议。

## 本地启动

项目根目录的 [xinglan-rtc.yaml](xinglan-rtc.yaml) 可用于本机联调。局域网联调时，将 `webrtc.advertisedAddress` 改为浏览器可达的服务器 IP。该地址用于生成 ICE candidate，媒体服务监听 `webrtc.webrtcRtpPort` 指定的 UDP 端口。

使用 Java 25 打包后，从项目根目录启动。

```bash
java -jar target/rtc-0.5-SNAPSHOT.jar --config xinglan-rtc.yaml
```

省略 `--config` 时，服务读取工作目录下的 `xinglan-rtc.yaml`。在 IntelliJ IDEA 中运行 `cn.duxinglan.App` 时，可将工作目录设为项目根目录，或通过程序参数指定配置文件路径。文件缺失、字段拼写错误或配置值无效时，服务会在监听端口前退出并记录错误。

### 浏览器 Demo

Demo 页面位于 `html/XingLanRtcDemo.html`，可通过 IntelliJ IDEA 的浏览器预览功能访问。页面使用原生 JavaScript 模块，需要通过 HTTP 打开。

Demo 默认使用“模拟音视频”：Canvas 生成动画视频，分辨率可选择 180p、360p、480p、720p、1080p、1440p 或 4K（默认 640×360），目标帧率可在页面选择 15、24、25、30、60、120 或 144 fps（默认 15），修改后点击底栏的“发布 / 切换视频”生效；Web Audio 生成 440 Hz 合成音，不申请真实摄像头或麦克风权限。选择“真实摄像头 / 麦克风”后，点击对应发布按钮才申请采集权限；切换媒体源在下一次发布或替换时生效。

底部“媒体信息”按钮可显示或隐藏右上角浮层。浮层每秒更新连接、ICE 和协商状态，以及各 RTP 流的 MID、SSRC、codec/PT、包数、字节、码率、视频帧数/帧率、音频采样/电平、丢包、抖动和 RTT。展开“媒体轨道明细”可查看方向、轨道状态及 MID 扩展 ID。缺少浏览器统计字段时显示“—”；后台标签页的 Canvas 和定时器可能受到浏览器节流。

点击“断开连接”可停止采集、模拟媒体生成和统计刷新并关闭信令/媒体连接；可点击底栏的“连接信令”重新连接。“打印当前 SDP”只打印现有连接的 SDP，不再另行申请设备权限。

先启动 RTC 服务，点击底栏的“连接信令”，连接成功后点击“申请节点”，可打开“媒体信息”确认初始协商完成，再使用底栏按钮发布媒体。分别使用摄像头、麦克风的发布按钮开始发送；“停止视频发布”和“停止音频发布”只停止对应轨道，再次点击发布按钮即可恢复。页面显示发布轨道的 MID。

- 发布端停止后保留原 transceiver，恢复时沿用该轨道的 MID。普通设备替换使用 `replaceTrack()`，成功后释放旧采集轨道。
- 服务端按发布会话和 MID 管理轨道。停止或参数变化时撤销旧发布、SSRC 映射及订阅；订阅端停用对应媒体行并清理播放器。恢复同一源轨道时复用未被拒绝的下行 MID，保留已有媒体行顺序，遵循 [RFC 3264 第 8 节](https://www.rfc-editor.org/rfc/rfc3264.html#section-8)。
- 信令沿用现有 Offer/Answer 消息。协商串行执行；发生双方同时发送 Offer 时，服务端保留本地 Offer，Demo 回滚后重试本地变化。Demo 等待 Answer 超过 30 秒会关闭连接并释放采集资源，可点击“连接信令”重新连接。
- 点击“开始共享屏幕”发布独立视频轨道，可同时发布摄像头和麦克风。点击“停止共享”或结束浏览器采集，会撤销共享并清理对应的远端播放器。共享只采集画面，重新开始时复用共享轨道的 MID。
- 当前仍依赖 SDP 声明的 SSRC 建立上行关联，跨设备联调仍待验证。

## 已完成

1. 改造 `App` 的 ICE candidate 配置，通过启动配置指定浏览器可达的媒体地址。 **已完成**。地址由 `xinglan-rtc.yaml` 中的 `webrtc.advertisedAddress` 指定。
2. 用现有 Demo 验证单机 WebRTC 转发。 **已完成**。使用同一台电脑的三个 Chrome 标签页，媒体连接指向本机局域网 IP。 验证结果如下：
   - 三个标签页均可收发音视频，视频为 AV1/PT `45`，音频为 Opus/PT `111`；统计确认有视频解码帧，以及非零的音频采样和能量。
   - 晚加入、退出重进后，媒体订阅和发布可恢复。
   - 全部端点退出后，会话、传输、UDP 上下文、发布者、订阅者及路由绑定的存活对象数均为 `0`。
   - 本次未覆盖跨设备验证和主观听音检查。验证结束后，临时服务已停止，摄像头与麦克风已释放。
3. 修复服务端默认 Payload Type 表的 VP9 RTX 冲突。 **已完成**。服务端首份 Offer 用统一 PT 表建立编号约定。已修正 VP9 主媒体载荷 PT `98` 与 RTX `99`、主媒体载荷 PT `100` 与 RTX `101` 的关联，并核对首份 Offer 和后续订阅 Offer 中的 PT 与 RTX `apt`。双浏览器联调已验证 AV1 和 Opus 的上下行 PT 一致。
4. 先让下行转发遵循订阅端 Answer，并验证正常音视频收发。 **基础实现及单机联调已完成（2026-12-10）**。
   - 保留服务端先发 Offer 和统一 PT 表；新增订阅在 Answer 确认前不发送 RTP，按 Answer 的媒体方向、拒绝状态及接受的格式限制下行。PT、编码、时钟频率、声道和 `fmtp` 采用严格匹配。
   - 下行仅转发本轮 Offer 与 Answer 共同确认的现有 RTP 头扩展，重新协商时替换确认结果，清除旧映射。该版本尚未支持 PT 重映射和 MID 头扩展，后续 PT 重映射见第 6 项。
   - 使用同一台电脑的两个 Chrome 标签页，通过本机局域网媒体地址联调；两端 ICE、DTLS 均连接成功，视频为 AV1/PT `45`，音频为 Opus/PT `111`。Chrome WebRTC Internals 的 `getStats()` 数据显示，约 15 秒内两端各新增 450 帧视频解码，音频收包、采样及能量持续增长，并有 RTCP SR、RR 和 PLI 反馈记录。
   - 现有 10 项测试全部通过；联调结束后已关闭测试页面和临时服务，释放摄像头与麦克风。

5. **按 MID 管理轨道停止、恢复及参数更新的基础流程已完成（2026-12-12）**。
   - 使用同机两个隔离 Chrome 页面和模拟音视频设备，媒体地址指向本机局域网 IP，验证停止、恢复及设备替换。视频连续停止、恢复三轮后仍沿用源 MID `2`，音频恢复仍沿用源 MID `3`；订阅端对应 MID 复用，重复操作不增加媒体行或播放器。
   - 视频停止后，订阅端视频播放器移除，音频收包和采样继续增长；恢复后视频重新解码。旧采集轨道在替换后处于 `ended` 状态。
   - 控制一次信令交叉以复现 Offer 冲突，观察到浏览器完成一次回滚，两端恢复 `stable` 并继续收发媒体。
   - 两端退出后，通过存活对象直方图确认会话、传输、UDP 上下文、Producer、Consumer 和路由绑定实例均无残留。现有 10 项测试及 Maven 打包通过，未新增或修改测试代码。
   - 未覆盖真实设备切换、跨设备和其他浏览器；本次验证使用模拟音视频，不包含主观听音。

6. **按订阅重映射 RTP Payload Type（2026-12-13）**。
   - 协商时生成并复用 `NegotiatedRtpPayload`，由编码处理器判断格式兼容性。每个 Consumer 独立维护上行到下行的直接映射，上下行协商确认后主动刷新。RTX 按 `apt` 关联主载荷，RED 同步改写外层和各数据块的 PT。
   - 同机使用可见的 Chrome 158 打开三个 Demo 标签页，A 发布模拟摄像头和麦克风，B、C 同时订阅。仅在浏览器运行时调整 Offer 的 PT 及关联参数，通过 `getStats()` 核对实际收发。下表各列依次列出 AV1 和 Opus 的 PT。

   | 协商动作 | A 发送 | B 接收 | C 接收 |
   | --- | --- | --- | --- |
   | 初始协商 | 45 / 111 | 45 / 111 | 45 / 111 |
   | C 更新接收格式 | 45 / 111 | 45 / 111 | 60 / 62 |
   | A 开始共享标签页并更新上行 PT | 55 / 57 | 45 / 111 | 60 / 62 |
   | A 停止共享并再次更新上行 PT | 51 / 53 | 45 / 111 | 60 / 62 |

   - 重新协商期间，C 的摄像头和音频接收 SSRC 保持不变，累计解码帧从 584 增至 1,980，音频采样从 1,768,800 增至 6,238,080。后台页恢复共享时浏览器拒绝采集，将 A 切回前台重试后复用 MID `5`，C 再次解码共享画面。统计中观察到 SR、RR 和 PLI。
   - 使用 JShell 单独验证 VP8 与 RTX 成组映射、缺少对应主载荷的 RTX 和同 PT 不同 VP9 Profile 的拒绝逻辑，以及多层 RED 改写、订阅间数据隔离、截断、非法块长度和填充边界。未验证浏览器实际发送 RED、弱网丢包重传、真实摄像头和麦克风、跨设备或其他浏览器。
   - Maven 离线测试 10 项全部通过，打包成功。三页退出后，存活对象直方图中未见会话、传输、UDP 上下文、Producer、Consumer 或路由绑定实例，Netty 泄漏检测未报告泄漏。
