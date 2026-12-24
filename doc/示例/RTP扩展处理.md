# RTP 扩展处理器

WebRTC 扩展处理位于 `src/main/java/cn/duxinglan/media/impl/webrtc/extension/`。

| 组件 | 职责 |
| --- | --- |
| `SdpExtensionHandler` | 生成 Offer 和 Answer 映射，识别远端参数并判断应答兼容性 |
| `VideoOrientationExtensionHandler` | 仅用于视频，校验 CVO 单字节长度并按下行编号原样转发 |
| `AudioLevelExtensionHandler` | 按 URI 协商，校验长度并按下行编号原样转发单字节数据 |
| `InboundRtpHeaderExtensionHandler` | 处理同一包内同类型的全部入站元素，校验并转换为类型化数据 |
| `InboundRtpHeaderExtensionResult` | 明确区分整包拒绝与允许接收但没有有效扩展 |
| `OutboundRtpHeaderExtensionHandler` | 按订阅端 ID 和媒体行 MID 生成出站元素 |
| `RtpHeaderExtensionRegistry` | 按扩展类型分方向注册、分组、查询当前协商映射及分派调用 |
| `MidRtpHeaderExtensionHandler` | 入站校验 MID 归属与重复元素；出站生成订阅端 MID |
| `TransmissionTimeOffsetExtensionHandler` | 按 SR 和下行 RTP 时钟估算发送偏移 |
| `AbsoluteSendTimeExtensionHandler` | 按服务器封包时间生成绝对发送时间 |

## SDP 协商

`ExtensionType` 定义 URI 和适用的媒体类型。注册表按类型分别索引 SDP、RTP 入站和 RTP 出站处理器。每种类型在每个方向只注册一次。默认 Offer 编号由 `OFFER_FORMATS` 单独配置。

`WebrtcProcessor` 负责媒体行、方向和编号校验。`SdpExtensionHandler` 通过 `accepts` 判断是否支持远端声明，使用 `createExtMap` 和 `createAnswer` 生成本地映射。音频电平只按 URI 识别，忽略附加参数。各会话独立维护编号与类型的映射。

## 入站

`WebrtcProducer.onRtpPacket` 在更新统计及处理 RTX 前，将解码后的扩展列表交给注册表。注册表根据当前上行协商把 ID 转成扩展类型，只分派已协商且已经注册的扩展。

MID 与 SDP/SSRC 归属冲突、或同一包重复携带 MID 时，处理器拒绝整包。MID 缺失时仍按已知 SSRC 接收。两个发送时间扩展长度错误只丢弃该元素，不影响媒体包和其他扩展。

处理器返回的类型化数据复制入站元素字节；跨执行器投递仍由 Consumer 的现有快照流程负责。旧的公开 `convertExtensions` 方法保留为转换兼容入口，实际收包路径直接检查完整结果中的整包接收许可。

## 出站

`WebrtcConsumer` 将源类型化扩展、订阅媒体行上下文及 MID 交给注册表。注册表只调用该下行媒体行已确认的处理器，并传入订阅端对应 ID。

MID 由订阅端媒体行独立生成，即使源包没有扩展也能发送；源 MID 不直接透传。发送时间扩展也由下行独立生成。

注册表不选择 one-byte/two-byte profile；生成元素后，仍由 `RtpExtensionProfileSelector` 根据当前协商结果决定编码格式。

## 新增扩展

1. 在 `ExtensionType` 定义 URI 和媒体类型。
2. 实现 `SdpExtensionHandler` 和所需的 RTP 入站、出站接口。无参数扩展可以沿用默认协商逻辑。
3. 在 `RtpHeaderExtensionRegistry.createStandard()` 按方向注册处理器。需要主动提供的扩展加入 `OFFER_FORMATS`，保留既有编号。
4. 共享处理器保持无会话状态。每个端点只使用本轮协商确认的映射。

## 视频方向

视频默认 Offer 使用 `a=extmap:4 urn:3gpp:video-orientation`。上下行按各自协商结果确定编号。CVO 单字节中的 C、F、R1/R0 分别表示摄像头朝向、翻转和旋转。服务端不变换画面，因此保留整个字节。长度非法时仅丢弃该元素。源包未携带 CVO 或订阅端未协商接收时，不生成该扩展。

### CVO 联调记录（2026-12-19）

同机两个无头 Chrome 159 页面使用 Demo 模拟视频。仅在发布页运行时将浏览器生成的 Offer 中 CVO 编号从 4 改为 14，订阅页保留默认编号。两端视频 MID 均为 `2`，上下行各自的 Offer 和 Answer 分别确认 ID 14 和 ID 4。

- 首次发布时，抓包对照同一 RTP 时间戳下的上下行报文。CVO 单字节头扩展元素从 `E0 00` 变为 `40 00`，首字节高四位从 14 改为 4，方向数据保持 `00`。另一个未携带 CVO 的上行包对应的下行包也未携带 CVO。订阅端累计解码 171 帧，丢包为 0。
- 停止发布后，订阅端统计中对应的入站视频流消失。恢复后复用 MID `2`，上下行 SDP 仍分别确认 ID 14 和 ID 4，下行再次抓到 `40 00`。订阅端新流累计解码 127 帧，丢包为 0。两端连接状态均为 `connected`，协商状态均为 `stable`。

模拟视频只观察到方向值 `00`，未验证非零方向值及手机横竖屏切换。

## 音频电平

每条音频媒体行默认只提供一条 `a=extmap:3 urn:ietf:params:rtp-hdrext:ssrc-audio-level`。处理器忽略附加参数，不生成、判断或改写语音活动位。对端显式关闭语音活动位时，接收端仍可能将该位当作有效数据。

上下行独立协商。源包没有已协商的电平数据时不生成扩展。数据长度不是 1 字节时丢弃该元素。订阅端未接受时不发送。转发时只更换扩展 ID，保留完整数据字节。

## Chrome 159 联调记录

同机两个 Chrome 页面使用 Demo 合成音频。通过 SDP、`getStats()` 和 `getSynchronizationSources()` 观察协商与转发。

- 未改写信令时，默认音频电平 ID 为 3。停止、恢复后保持 connected 和 stable。接收包从 114 增至 492，采样从 109440 增至 471840，丢包为 0，电平约 0.0224。
- 仅在页面运行时为上行 Offer 附加 `vad=off`，服务端 Answer 无附加参数，订阅端仍能读到非零电平。随后从上行 Offer 删除电平扩展，订阅端不再读到电平，音频继续接收。
- 在运行时从下行 Answer 删除电平扩展，订阅端未读到电平，接收包从 115 增至 130，丢包为 0。

IntelliJ IDEA 内置 Maven 执行 `package`，已有 10 项测试通过。未新增或修改测试代码。浏览器验证未逐字节比较 RTP 数据，也未注入长度异常的音频电平元素。

## 发送时间扩展

两个字段均占三字节。入站只校验长度，不把源时间字段送入路由。下行按当前订阅端确认的方向和 ID 独立生成，即使源包没有携带对应扩展。

- 视频 `toffset` 默认 ID 为 1。按 [RFC 5450](https://www.rfc-editor.org/rfc/rfc5450.html) 的偏移定义，以最近一次主流 SR 到达服务器的单调时钟时刻为参考，将经过的时间按下行 PT 时钟频率换算成刻度，加上 SR 的 RTP 时间戳，再减去本包 RTP 时间戳。按 32 位环形差值取有符号结果，负数表示提前发送。缺少 SR、时钟频率无效或结果超出有符号 24 位范围时省略。该估算把 SR 到达时刻视作源端报告时刻，受上行延迟和抖动影响，不能用于测量端到端单向延迟。
- 音视频 `abs-send-time` 默认 ID 为 5。按 [WebRTC 定义](https://webrtc.googlesource.com/src/+/refs/heads/main/docs/native-code/rtp-hdrext/abs-send-time/README.md) 在订阅端媒体执行器封包时采样服务器墙钟，取秒低 6 位及小数高 18 位，每 64 秒回绕。采样后仍有编码、加密及 UDP 排队开销。

联调时先对照订阅端 SDP 和下行 RTP 编号。核对首份 SR 前后偏移字段的出现时机，将三字节按大端补码解读，并比对同一帧各包的发送间隔。将绝对时间字段按无符号整数除以 262144，与服务器封包时刻对 64 秒取模的结果比较。重新协商移除扩展后，确认后续包不再携带对应字段。

### 发送时间联调记录（2026-12-25）

同机两个无头 Chrome 159 页面使用 Demo 模拟音视频，通过 tshark 抓取回环接口上的 RTP 头。视频使用 AV1/90000（PT 45），音频使用 PT 111。上下行 SDP 均确认视频 ID 1 和音视频 ID 5。

- 共观察到 760 个下行视频包、2,566 个下行音频包，均含绝对发送时间。各流与抓包时间的中位偏差约为 0.05～0.07 ms，音视频均观察到 64 秒回绕。
- 上行视频未携带 toffset。两次恢复发布后，下行分别有 14 和 22 个视频包未携带偏移，随后持续携带。第二次恢复时，首个下行偏移出现在收到源视频 SR 约 5.2 ms 后。
- 最后一次恢复后，订阅端统计显示视频已解码 302 帧，音视频丢包均为 0。此次未覆盖负偏移、超范围偏移及公网抖动。
