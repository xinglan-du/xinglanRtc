# RTP 扩展处理器

WebRTC 扩展处理位于 `src/main/java/cn/duxinglan/media/impl/webrtc/extension/`。

| 组件 | 职责 |
| --- | --- |
| `InboundRtpHeaderExtensionHandler` | 处理同一包内同类型的全部入站元素，校验并转换为类型化数据 |
| `InboundRtpHeaderExtensionResult` | 明确区分整包拒绝与允许接收但没有有效扩展 |
| `OutboundRtpHeaderExtensionHandler` | 按订阅端 ID 和媒体行 MID 生成出站元素 |
| `RtpHeaderExtensionRegistry` | 按类型分方向注册、分组、查询当前协商映射及分派调用 |
| `MidRtpHeaderExtensionHandler` | 入站校验 MID 归属与重复元素；出站生成订阅端 MID |
| `TransmissionTimeOffsetExtensionHandler` | 校验 toffset 为三字节，再按下行 ID 转发 |

## 入站

`WebrtcProducer.onRtpPacket` 在更新统计及处理 RTX 前，将解码后的扩展列表交给注册表。注册表根据当前上行协商把 ID 转成类型，只分派已协商且已经注册的扩展。

MID 与 SDP/SSRC 归属冲突、或同一包重复携带 MID 时，处理器拒绝整包。MID 缺失时仍按已知 SSRC 接收。toffset 长度错误只丢弃该元素，不影响媒体包和其他扩展。

处理器返回的类型化数据复制入站元素字节；跨执行器投递仍由 Consumer 的现有快照流程负责。旧的公开 `convertExtensions` 方法保留为转换兼容入口，实际收包路径直接检查完整结果中的整包接收许可。

## 出站

`WebrtcConsumer` 将源类型化扩展、订阅媒体行上下文及 MID 交给注册表。注册表只调用该下行媒体行已确认的处理器，并传入订阅端对应 ID。

MID 由订阅端媒体行独立生成，即使源包没有扩展也能发送；源 MID 不直接透传。toffset 只转发有效的三字节数据，本次没有实现时间基准重算。

注册表不选择 one-byte/two-byte profile；生成元素后，仍由 `RtpExtensionProfileSelector` 根据当前协商结果决定编码格式。

## 新增扩展

1. 在 `ExtensionType` 中定义稳定 URI，并按需要补齐 SDP 支持和默认 Offer 配置。
2. 新增具体处理类，实现入站、出站接口之一或两者。入站负责长度、字段和身份校验，出站负责该方向的数据生成、映射或重算。接口没有默认空实现。
3. 在 `RtpHeaderExtensionRegistry.createStandard()` 的对应方向列表中注册。每个方向同一类型只能注册一次，重复注册在初始化时记录错误并抛出异常。两个注册列表分别决定入站校验顺序和出站元素顺序，调整列表中的位置即可改变顺序；默认均为 MID 在前、toffset 在后。顺序不依赖枚举声明或源包元素排列；同类型内保留源元素顺序。
4. 无需向 Producer 或 Consumer 增加具体扩展类型的条件分支。标准处理器共享且无会话状态；未来若需序号、发送记录等可变状态，应从所属媒体执行器管理的上下文取得，不能直接存进共享处理器。

## 本轮验证

使用 IntelliJ IDEA 内置 Maven 执行 `-q test`，编译及已有 10 项测试通过；`git diff --check` 通过。未新增或修改测试代码。本轮未做浏览器端到端复验，现有测试不覆盖全部新处理器的拒绝与生成组合。
