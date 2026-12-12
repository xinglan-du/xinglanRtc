# MID 扩展联调

本轮实现以 SDP 已声明 SSRC 的 WebRTC 轨道为范围，依据 [RFC 8285](https://datatracker.ietf.org/doc/html/rfc8285) 和 [RFC 8843 §15.2](https://www.rfc-editor.org/rfc/rfc8843.html#section-15.2)。2026-12-12 已完成下述同机双 Chrome 页面联调，媒体走本机局域网地址；跨设备及协议边界场景仍未执行。

## 已实现范围

- 音频、视频的本地 Offer 均声明 `urn:ietf:params:rtp-hdrext:sdes:mid`。默认 ID 为 2，转发时读取当前媒体行确认的 ID。
- `extmap` 保留 ID、方向、URI 和附加参数。Answer 沿用 Offer 的 ID 并反转方向，不接受越过 Offer 范围的扩展。当前支持的 MID、toffset 不启用携带未知附加参数的映射。
- 下行每个 RTP 包根据订阅媒体行生成 UTF-8 MID，不复制源端 MID；即使上游未携带扩展，仍可生成下行 MID。未确认或已撤销的下行扩展不发送。
- 上行仍按已登记的 SSRC 分流。如果报文携带已协商的 MID，必须匹配该 SSRC 的 SDP 媒体行；冲突或重复 MID 元素直接丢弃。未携带 MID 时继续使用已知 SSRC。
- 混合格式能力按当前 Offer/Answer 的会话级和媒体级声明确认。允许 mixed 时逐包选择最紧凑格式；否则按整条下行媒体行固定格式，ID 超过 14 或 MID 超过 16 字节时使用 two-byte。
- toffset 只转发三个字节的有效字段长度，时间基准与偏移重算尚未实现。

## 局域网验证步骤

1. 按 README 启动服务和两个浏览器端点，保存首轮 Offer/Answer，确认音视频媒体行均正确确认 MID 扩展 ID 和方向。
2. 在发布端同时发布音频、摄像头和屏幕，在订阅端记录新增媒体行的 MID。对照服务端解密后的入站、加密前的出站 RTP，确认下行 MID 等于订阅媒体行 MID，下行扩展 ID 等于订阅端确认的 ID。
3. 上游 MID 与订阅 MID 不同时，确认订阅端仍持续解码。通过 `getStats()` 检查入站视频 `framesDecoded`、音频 `totalSamplesReceived` 持续增长，并核对 codec/PT。
4. 反复停止、恢复、替换摄像头和屏幕，保存每轮 SDP，核对旧扩展映射撤销、下行 MID 归属，以及其他轨道持续收发。
5. 用可控制 SDP/RTP 的协议客户端分别覆盖 MID 扩展被拒绝、方向受限、重新协商移除、不同端使用不同 ID、ID 大于 14、MID 超过 16 字节，以及会话级和媒体级 mixed 声明。普通浏览器界面无法单独控制这些条件。
6. 协议客户端发送与已知 SSRC 不匹配的 MID、重复 MID 元素，确认被丢弃且未进入统计；省略 MID 时应继续按已知 SSRC 接收。

## 尚未覆盖

- 不支持在 SDP 完全未声明 SSRC 时仅凭首个 MID 报文动态建立发布流，也不根据未知 SSRC 自动迁移轨道。
- `extmap` 映射当前使用媒体级声明；会话级 `extmap` 映射及扩展 ID 4096–4351 的备选协商未实现。
- 尚未实现音频电平、视频方向、TWCC 和 RID，不应据此宣称具备拥塞控制。
- 已有 JUnit 用例覆盖 RTP 扩展编解码和 SRTP 等基础功能，没有覆盖本轮新增的完整协商状态组合。本轮没有新增或修改测试代码。

## 修改文件

- `src/main/java/cn/duxinglan/sdp/entity/media/ExtMap.java`、`src/main/java/cn/duxinglan/sdp/entity/MediaDescription.java`、`src/main/java/cn/duxinglan/sdp/parse/media/parser/ExtMapLineParser.java`：扩展属性模型和解析。
- `src/main/java/cn/duxinglan/media/impl/webrtc/sdp/extmap/ExtensionType.java`、`src/main/java/cn/duxinglan/media/impl/webrtc/sdp/WebrtcProcessor.java`：MID 登记、Offer/Answer 生成和校验。
- `src/main/java/cn/duxinglan/media/impl/context/OutboundMediaContext.java`、`src/main/java/cn/duxinglan/media/impl/webrtc/MediaLineInfo.java`、`src/main/java/cn/duxinglan/media/impl/protocol/rtp/extension/RtpExtensionProfileFactory.java`：当前媒体行的混合格式确认和格式选择。
- `src/main/java/cn/duxinglan/media/impl/webrtc/producer/WebrtcProducer.java`、`src/main/java/cn/duxinglan/media/impl/webrtc/consumer/WebrtcConsumer.java`：上行一致性校验和下行 MID 生成。
- `README.md`、本文件：进度、验证步骤与实现边界。

## 本轮验证

使用 IntelliJ IDEA 内置 Maven 执行 `-q -DskipTests compile` 和 `-q test`，均成功；已有 10 项 JUnit 测试全部通过。`git diff --check` 通过。上述自动检查不代表浏览器联调或新增协商组合已验证。

## 2026-12-12 可见 Chrome 联调结果

环境为用户当前可见的 Chrome、两个独立页面，RTC 媒体地址 `10.240.1.121:28889`，页面由 `127.0.0.1:8765` 提供。按用户选择，只使用临时 Canvas 视频和 Web Audio 振荡器音频，通过页面原有发布、停止按钮操作；未采集真实摄像头或麦克风，未修改 Demo 或测试代码。

### 已观察到的正常行为

- 两端 ICE、连接状态均为 `connected`，协商最终回到 `stable`；双方同时发布音频和视频。视频实际使用 AV1/PT 45，音频使用 Opus/PT 111，订阅端存在持续增长的解码帧和音频采样。
- A 视频上行 MID 2、音频上行 MID 3；B 对应订阅视频 MID 3、音频 MID 2。B 视频上行 MID 4、音频上行 MID 5；A 对应订阅视频 MID 4、音频 MID 5。
- A 视频停止、恢复共三轮，源 MID 2 和订阅 MID 3 复用；B 视频停止、恢复一轮，源和订阅 MID 4 复用。停止后订阅媒体行为 inactive，视频播放器移除；恢复后重新解码。
- A、B 各完成一次音频停止、恢复，源及对应订阅 MID 复用，订阅音频播放器随之移除、恢复。A 音频停止期间，B 视频解码帧从 241 增至 392；B 音频停止期间，A 视频解码帧从 634 增至 724。
- 重复操作后双方各保持 6 条媒体行（含最初两条占位媒体行），未观察到媒体行持续累加。
- Chrome `getParameters()` 确认 A 活动音视频轨道协商了 MID URI，扩展 ID 为 2。本轮未抓取解密 RTP 字节，因此没有单独断言线上 MID 元素内容或编码 profile。

### 首次联调未通过项：重新协商影响其他发布流（后续修复见下节）

不能将本次结果标为“轨道互不影响”全部通过。部分重新协商会撤销并重建仍在发布的其他轨道，导致下行 SSRC 和接收统计重置。

- 12:05:22 停止 A 视频时，服务端除撤销视频 MID 2，还撤销并重建音频 MID 3；随后 B 的视频 MID 4 和音频 MID 5 也被重建。B 音频累计计数随之重置。
- 12:07:03 和 12:07:41 后续两次停止 A 视频时，日志只撤销对应视频，音频样本可连续增长，说明问题取决于重新协商参数变化，不是每次操作必然发生。
- 12:08:48 停止 B 视频时再次重建仍在发送的音频 MID 5，并触发 A 发布流重建。A 订阅音频采样从 9866400 降到新统计实例的 362400，表明统计对象/SSRC 发生切换。
- 当前代码在 `WebrtcSession.onMediaLinesParsed` 对完整 `MediaLineInfo.Info` 执行 equals 比较；任何差异都会撤销发布。尚未确认具体变化字段，不能据此断言根因；下一步应比较触发前后的 SSRC、载荷格式和反馈参数，并检查本地 Offer 是否重新扩大了已有媒体行的格式范围。

本轮仅验证并记录问题，未为该问题改动生产代码。临时服务日志保存在 `/tmp/xinglanRtc-visible-lan.log`，包含会话及信令信息，不应原样提交或对外分发。

### 清理和未覆盖范围

两端通过页面原有 pagehide 清理路径停止模拟轨道并关闭连接，Chrome 确认连接 closed、发送轨道 ended；结果页面保留为停止前统计快照。临时 RTC 与 HTTP 服务已停止。

未覆盖真实设备、跨设备、同类多视频轨道/屏幕共享、不同扩展 ID、two-byte 线上报文、扩展方向拒绝及移除的协议客户端验证。音频使用合成信号，未做主观听音质量评估。

## 重新协商重建发布流：修复及复验

2026-12-12 继续排查并完成修复。诊断版服务记录到：已有音频在后续服务端 Offer/浏览器 Answer 中由 PT 111 扩展为 PT 111、63，视频增加 PT 103、104，并改变 RTCP 反馈集合；SSRC 数值未变，但其描述对象也出现差异。原先对整个 Info 使用 equals，因而撤销了仍在发送的发布轨道。

### 修复内容

- `src/main/java/cn/duxinglan/media/impl/webrtc/sdp/WebrtcProcessor.java`：对已有上行媒体行，后续本地 Offer 使用当前协商范围与默认支持能力的交集；Answer 的反馈能力同样取双方交集。使用独立载荷副本，避免修改共享默认表或上一轮快照。
- `src/main/java/cn/duxinglan/sdp/entity/rtp/RtpPayload.java`：新增格式比较，比较 PT、编码、时钟、声道和 fmtp，排除 RTCP 反馈集合。
- `src/main/java/cn/duxinglan/media/impl/webrtc/MediaLineInfo.java`：发布生命周期比较 SSRC 集合、SSRC 分组和载荷格式，排除 CNAME/MSID 等描述信息；实际 SSRC、分组、PT 或格式变化仍触发重建。
- `src/main/java/cn/duxinglan/media/impl/webrtc/WebrtcSession.java`：使用上述语义比较决定发布撤销和重建，保留必要的 SSRC/PT 变化日志，移除诊断阶段的完整载荷打印。

### 可见 Chrome 复验

仍使用用户可见的两个 Chrome 页面，以及临时 Canvas/Web Audio 模拟媒体，不采集真实设备。

1. A 发布音视频，B 晚加入订阅，再新增 B 视频和音频发布。已有 A 音视频保持原发布版本。
2. A 视频停止、恢复三轮，B 视频停止、恢复一轮；源和订阅 MID 复用，停止移除播放器，恢复出现新解码帧。未操作音频订阅 SSRC 保持不变：B 接收 A 音频始终为 `1138855574`，采样从 `59040` 增长至 `5339040`，直到主动停止 A 音频。
3. A、B 音频各停止、恢复一轮。A 音频停止期间，B 的视频 SSRC `1348014084` 保持不变，解码帧从 246 增至 367；B 音频停止、恢复期间，A 的视频 SSRC `2128374113` 保持不变，解码帧从 177 增至 806。
4. 双方最终均为 connected/stable，仍各 6 条媒体行；视频 AV1/PT 45，音频 Opus/PT 111。主动停止后重新发布的目标轨道可以更换订阅 SSRC；本次重点验证的是未操作的其他轨道保持稳定。
5. 修复版日志统计：4 次初始 Producer 创建、6 次主动停止对应的撤销、6 次恢复对应的创建；没有额外的参数变化重建，也没有 ERROR。日志为 `/tmp/xinglanRtc-renegotiation-fixed.log`，诊断记录为 `/tmp/xinglanRtc-renegotiation-diagnosis.log`，不提交原始日志。

执行 IntelliJ IDEA 内置 Maven `-q test package` 成功，已有 10 项测试全部通过；`git diff --check` 通过。未新增或修改测试代码。本次复验范围内未再复现该缺陷；真实设备、跨设备、真实格式变化的联调仍未覆盖。

两端已走页面清理路径，确认 connectionState 为 closed、模拟发送轨道为 ended；临时 RTC/HTTP 服务已停止。Chrome 保留绿色结果提示和冻结统计供查看，改动未提交。

## 页面内模拟媒体与实时信息面板

本轮将控制台临时模拟代码接入正式 Demo，默认使用模拟媒体。新增 `html/js/mediaSources.js` 管理 Canvas、定时器和 AudioContext 的获取与释放，`html/js/mediaStats.js` 负责只读 getStats 采样及右侧渲染，`html/demo.css` 提供左右布局；同步修改 `XingLanRtcDemo.html`、`main.js`、`localMedia.js`、`ui.js` 和 `peerConnection.js`。

- 媒体源选择对下一次发布/替换生效；模拟模式不调用 getUserMedia。真实采集仅在明确点击发布后请求权限。
- 停止、替换、失败及关闭时释放对应轨道与生成资源；页面有“断开连接”按钮。统计每轮完成后才安排下一轮，关闭后不再回写页面。
- 首次采样、SSRC 更换或计数回退时重新建立速率基线。停用媒体行的旧 RTP 报告不作为活动流展示，断开后保留明确标注的最后采样快照。
- 在创建发布 transceiver 前校验是否已收到初始远端描述，过早发布只显示提示，不越过节点协商。

已执行所有 Demo JavaScript 文件的 `node --check`，以及 `git diff --check`。可见 Chrome 通过页面按钮验证模拟音视频收发、视频停止/恢复和断开清理，未向控制台注入模拟脚本；截图确认右侧优先显示 RTP 统计，轨道明细折叠显示。最终版接收端显示 AV1/PT 45 的解码帧、Opus/PT 111 的采样持续增长，码率、抖动及 RTT 正常更新；发送端显示采集时长和编码统计。真实设备模式未做采集验证，未新增或修改测试代码。

连续刷新旧会话期间曾出现一次已返回节点 ID、但未收到初始 Offer 的现象，未定位根因；重启临时 RTC 服务后最终页面启动与收发验证正常。这一现象不应被宣称为已修复。临时服务日志为 `/tmp/xinglanRtc-demo-panel.log` 和 `/tmp/xinglanRtc-demo-panel-final.log`。

验证结束后两端均通过“断开连接”按钮关闭，面板显示 closed 和“统计已停止”；临时 RTC/HTTP 服务已停止。Chrome 页面保留供查看。
