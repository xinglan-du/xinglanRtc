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

### 近期目标

以局域网内的部署与联调为验证范围，不安排公网服务器部署或外网连通性验证。

1. ~~改造 `App` 的 ICE candidate 配置，通过启动配置指定浏览器可达的媒体地址。~~ **已完成**。~~地址由 `xinglan-rtc.yaml` 中的 `webrtc.advertisedAddress` 指定。~~
2. ~~用现有 Demo 验证单机 WebRTC 转发。~~ **已完成**。~~使用同一台电脑的三个 Chrome 标签页，媒体连接指向本机局域网 IP。~~ 验证结果如下：
   - ~~三个标签页均可收发音视频，视频为 AV1/PT `45`，音频为 Opus/PT `111`；统计确认有视频解码帧，以及非零的音频采样和能量。~~
   - ~~晚加入、退出重进后，媒体订阅和发布可恢复。~~
   - ~~全部端点退出后，会话、传输、UDP 上下文、发布者、订阅者及路由绑定的存活对象数均为 `0`。~~
   - 本次未覆盖跨设备验证和主观听音检查。~~验证结束后，临时服务已停止，摄像头与麦克风已释放。~~
3. ~~修复服务端默认 Payload Type 表的 VP9 RTX 冲突。~~ **已完成**。~~服务端首份 Offer 用统一 PT 表建立编号约定。已修正 VP9 主 PT `98` 与 RTX `99`、主 PT `100` 与 RTX `101` 的关联，并核对首份 Offer 和后续订阅 Offer 中的 PT 与 RTX `apt`。双浏览器联调已验证 AV1 和 Opus 的上下行 PT 一致。~~
4. ~~先让下行转发遵循订阅端 Answer，并验证正常音视频收发。~~ **基础实现及单机联调已完成（2026-12-10）**。
   - ~~保留服务端先发 Offer 和统一 PT 表；新增订阅在 Answer 确认前不发送 RTP，按 Answer 的媒体方向、拒绝状态及接受的格式限制下行。PT、编码、时钟频率、声道和 `fmtp` 采用严格匹配。~~
   - ~~下行仅转发本轮 Offer 与 Answer 共同确认的现有 RTP 头扩展，重新协商时替换确认结果，清除旧映射。~~ 尚未实现 PT 重映射和 MID 扩展支持。
   - ~~使用同一台电脑的两个 Chrome 标签页，通过本机局域网媒体地址联调；两端 ICE、DTLS 均连接成功，视频为 AV1/PT `45`，音频为 Opus/PT `111`。Chrome WebRTC Internals 的 `getStats()` 数据显示，约 15 秒内两端各新增 450 帧视频解码，音频收包、采样及能量持续增长，并有 RTCP SR、RR 和 PLI 反馈记录。~~
   - ~~现有 10 项测试全部通过；联调结束后已关闭测试页面和临时服务，释放摄像头与麦克风。~~
5. **下一步补充协商边界与跨设备验证。** 验证拒绝媒体行、未接受的格式、相同 PT 对应不同编码参数，以及重新协商后移除格式或扩展的行为；继续核对上下行 SDP 与实际 RTP。尚未覆盖跨设备、其他编码和主观听音检查；回环媒体地址测试曾出现第二端点连接失败，原因待定位。

### 中期目标

以扩展 WebRTC 特性为主，在现有音视频转发基础上，逐步完善媒体协商、网络连通和多种媒体传输能力。

- 扩展媒体轨道管理与重新协商，支持动态添加、移除和替换音视频轨道，以及摄像头切换、屏幕共享和暂停、恢复发布。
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
