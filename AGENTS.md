# xinglanRtc 开发规范

本文件适用于整个仓库，在用户的通用开发规范基础上补充项目约定。子目录的 `AGENTS.md` 可补充其范围内的具体要求。

## 项目定位与许可

- 本项目是基于 Java 和 Netty 的实时音视频服务器。当前实现以 WebRTC 媒体转发为主，项目目标和路线图见 [README.md](README.md#项目目标)。房间、媒体流和路由的通用逻辑应独立于 WebRTC 或未来的 SIP 信令实现。
- 项目采用 XinglanRtc Non-Commercial License（XNCL），仅允许个人学习、研究和非商业使用；不得将代码或衍生作品用于商业场景。
- 仓库不接受 Pull Request。不要擅自创建 PR、发布制品或执行任何对外分发操作。
- 新建 Java 源文件时，保留项目现有版权与许可文件头；修改已有文件时不得删除或改写该文件头。

## 技术栈与环境

- 项目使用 Maven 构建，构建入口为根目录的 `pom.xml`。
- 本地开发使用 macOS，Java 25 由 jenv 管理。先用 `jenv version` 和 `java -version` 确认当前环境。
- 命令行构建优先使用 IntelliJ IDEA 自带的 Maven，执行前确认路径。未经用户明确同意，不安装全局 Maven。
- 核心依赖包括 Netty 4.2、Bouncy Castle、SLF4J/Logback、Jackson、Lombok、JSpecify 和 JUnit 6。
- 未经明确需要，不新增依赖；新增前先确认 JDK 或现有依赖无法满足需求，并在 `pom.xml` 的 `<properties>` 中统一管理可复用版本号。

在仓库根目录执行以下命令。按本次改动选择对应的 Maven 命令。

```bash
IDEA_MAVEN="$HOME/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn"
test -x "$IDEA_MAVEN" && "$IDEA_MAVEN" test
test -x "$IDEA_MAVEN" && "$IDEA_MAVEN" -DskipTests package
test -x "$IDEA_MAVEN" && "$IDEA_MAVEN" -Dtest=SrtpAesCmTest test
```

## 目录与职责

- `src/main/java/cn/duxinglan/media/core`：媒体会话、端点、生产者、消费者和路由等核心抽象。
- `src/main/java/cn/duxinglan/media/impl`：WebRTC、DTLS、ICE、RTP/RTCP、SRTP/SRTCP 等具体实现。
- `src/main/java/cn/duxinglan/media/impl/protocol`：协议数据结构、编解码和协议工具类。
- `src/main/java/cn/duxinglan/media/transport`：UDP 通道及传输层数据对象。
- `src/main/java/cn/duxinglan/media/service` 和 `src/main/java/cn/duxinglan/media/config`：服务启动、关闭和配置。
- `src/main/java/cn/duxinglan/room`：房间与端点的组织和路由绑定。
- `src/main/java/cn/duxinglan/sdp`：SDP 实体和解析逻辑。
- `src/main/java/cn/duxinglan/ice`：STUN/ICE 消息与属性实现。
- `src/test/java`：JUnit 测试；协议算法优先使用 RFC 或其他公开规范中的固定测试向量。

新增代码应放入职责最接近的现有包。协议模型、状态上下文和业务编排必须分离，避免把报文解析、密码学计算和会话调度堆叠在同一个类中。

## Java 编码要求

- 包名全小写；类、接口、枚举和 `record` 使用 PascalCase；字段和方法使用 camelCase；常量使用 `UPPER_SNAKE_CASE`。
- 名称应表达协议或业务语义。保留协议标准缩写的惯用拼写，如 RTP、RTCP、SRTP、SRTCP、SSRC、ROC、DTLS、ICE；不要引入同一术语的另一套大小写形式。
- 局部变量显式声明类型，禁止使用 `var`。`if`、`else if` 和 `else` 始终使用大括号，分支体另起一行并缩进。
- 优先复用现有实现。仅在能减少样板代码且资源所有权和可变状态仍清晰时使用 Lombok。
- 默认保持现有公开 API 兼容；如需改变方法签名、报文字段或状态机行为，必须同步检查所有调用方和测试。
- 不做与当前任务无关的大范围格式化、重命名或重构，不覆盖工作区中已有的未提交修改。

### Javadoc

- 新增或修改的类、接口、枚举及 `record` 必须提供职责清晰的 Javadoc；`record` 还必须逐项说明组件的 `@param`。
- 新增或修改的成员变量必须用 Javadoc 说明业务或协议含义，尤其要写清单位、位宽、有效范围和是否为无符号值。
- 新增或修改的方法必须提供 Javadoc，包含每个参数的 `@param` 和非 `void` 返回值的 `@return`；存在可抛异常时补充准确的 `@throws`。
- 方法内用 `//` 说明新增或修改的关键处理步骤，包括协议字段含义、状态提交、跨线程移交、边界校验和资源释放。连续步骤共用一条说明，解释实现约束或处理原因。涉及标准行为时标注 RFC 编号和章节，例如 RFC 3550、RFC 3711。

### 校验、异常与日志

- 对可预期的非法网络报文、长度不足或报文认证失败，在协议处理入口按既有约定丢弃报文或返回安全失败结果，并记录必要上下文。高频失败的日志应避免淹没正常收包日志。
- 调用参数不合法、业务规则不满足或初始化无法继续时，按调用契约抛出语义明确的异常。抛出前记录原因和必要上下文。捕获后重新抛出时保留原始异常及堆栈。
- 对调用方能安全恢复的失败，记录原因后返回约定的失败结果。禁止用 `null` 或无含义的默认值静默吞掉异常。
- 捕获异常后不得继续返回看似成功但内容不完整的报文。若方法分配了 `ByteBuf`，失败路径必须正确释放或明确移交所有权。
- 使用 SLF4J 参数化日志。日志应包含必要的 SSRC、序列号、报文类型等定位信息，但严禁输出主密钥、盐值、派生密钥、完整认证标签或其他敏感密钥材料。

## 实时协议实现要求

- 解析前先校验可读长度、协议版本、计数字段和扩展长度，任何偏移计算都不得越过 `readerIndex()` 到 `writerIndex()` 的有效范围。
- 网络协议整数默认使用网络字节序（大端序）。Java 没有无符号基本类型，读取 16/32 位无符号字段时使用 Netty 的 `getUnsignedShort`、`getUnsignedInt` 或显式掩码，并选择足够宽的承载类型。
- 位运算必须明确位宽和掩码；移位前先提升到目标宽类型，避免符号扩展。协议常量不得散落为魔法数字。
- RTP 固定头之外还可能包含 CSRC、Header Extension 和 Padding。新增或修改报文处理逻辑时，不得假设头部永远是 12 字节。
- RTP 序列号为 16 位，时间戳和 SSRC 为 32 位；比较序列号、处理乱序和回绕时必须使用环形序号语义，不能用普通有符号大小比较替代。
- RTCP 长度字段以 32 位字为单位且不包含公共头的第一个字；处理复合 RTCP 包时必须逐包校验边界。
- 协议状态通常按 SSRC 隔离。WebRTC 会话的可变媒体状态由所属媒体执行器串行处理。引入跨线程状态时说明读写方、任务提交边界和关闭顺序，避免在媒体执行器上阻塞等待握手或其他会话。

### WebRTC SDP 协商与统一 Payload Type

项目采用服务端先发 Offer 的方式，用同一套默认 Payload Type（PT）表约定各 WebRTC 端点的音视频编号。开发时优先维护这套约定，默认转发路径在上下行协商一致时沿用源流的 PT。

现有信令顺序如下。

1. 客户端通过 WebSocket 申请端点。服务端先发送包含占位视频和音频媒体行的 Offer，使用 `WebrtcSdpDefault` 的默认 PT 表。浏览器应用该 Offer 并返回 Answer。
2. 浏览器开始推流时新增 `sendonly` 媒体行，再向服务端发送 Offer。服务端处理该 Offer 并返回 Answer，登记入站媒体流。
3. Router 将发布流绑定到订阅会话。服务端为订阅端添加发送媒体行，使用同一套默认 PT 表发出新的 Offer，订阅端返回 Answer。当前 Consumer 改写下行 SSRC，直接沿用源流 PT，依赖两端协商使用一致的编号。

- 维护默认表时检查 PT 唯一性及编码参数。RTX 的 `apt` 必须指向同一媒体行中对应的主载荷。VP9 Profile 0 使用主 PT `98` 和 RTX PT `99`，Profile 2 使用主 PT `100` 和 RTX PT `101`。
- 完善协商时，以上行和下行各自的 Offer/Answer 确认媒体行方向、编码、时钟频率、声道及影响兼容性的 `fmtp`。浏览器后续 Offer 可能增加格式，订阅端 Answer 也可能只接受一部分格式。新一轮协商的结果确认后，再用于对应媒体行的转发。遇到 PT 相同但格式不同、订阅端未接受该格式等情况，应按协商结果处理。
- RTP 头扩展按 URI 对照两端的协商结果，发送时使用订阅端对应的扩展 ID。涉及 MID 时，使用订阅会话对应的媒体行标识。RTCP 报告使用该方向的 SSRC 和统计，PLI 按订阅绑定回到源流。
- 联调时对照服务端首份 Offer、浏览器推流协商、服务端订阅协商和实际 RTP。用 `getStats()` 核对上下行的 codec/PT、视频解码帧和音频采样，再验证 RTCP SR、RR 和 PLI。

## Netty `ByteBuf` 规范

- 明确每个方法对 `ByteBuf` 的所有权：是否消费 `readerIndex`、是否修改 `writerIndex`、是否 retain、由谁 release。公开方法的 Javadoc 必须说明非直观的所有权行为。
- 只读随机访问优先使用 `get*`；确实需要推进读取位置时才使用 `read*`。写入前检查或分配足够容量。
- 同时支持堆缓冲区和直接缓冲区，不得依赖 `array()` 或假定 `hasArray()` 为真；优先使用 `nioBuffer()`、`getBytes()` 或 Netty 提供的访问方法。
- 从 `ByteBuf` 获得的 `ByteBuffer` 可能共享内容和索引视图。临时修改其 position/limit 时使用 duplicate/slice，或确保在 `finally` 中恢复，避免污染后续处理。
- 分配新缓冲区后，异常分支必须释放；返回缓冲区时不要提前释放。测试中可开启 Netty paranoid leak detection 排查引用计数问题。
- 将缓冲区交给异步任务前，明确任务持有的引用或副本，并检查正常完成、提交被拒、关闭时跳过任务和队列清理等路径。

## SRTP/SRTCP 与密码学规范

- `SRtpContext`、`SRtcpContext` 和 `SrtpKeyDerivationFunction` 属于高风险代码。修改时必须对照 RFC 3711，并使用标准测试向量验证，而不是只做加解密自洽测试。
- 每个 SSRC、方向和安全配置维护独立上下文。`Cipher` 和 `Mac` 均不是线程安全对象，不得跨并发流共享同一实例。
- SRTP 处理顺序应保持：接收时先验证认证标签，再解密；发送时先加密，再对规定范围和 ROC 计算认证标签。
- 认证标签比较必须使用恒定时间比较方法，如 `MessageDigest.isEqual`。
- ROC、最高已接收序列号和包索引是有状态数据。认证失败的报文不得推进已确认状态。修改包索引逻辑时，验证首次收包、乱序、重复包和 `65535 -> 0` 回绕。
- 计算 IV、认证输入和截断标签时，明确每个字段的位宽、字节序及参与范围。不要通过有符号强转或隐式截断表达规范要求。
- 校验密钥、盐值、认证标签和报文长度后再进行数组切片或密码学运算；不得静默接受不匹配的 profile 参数。
- 敏感字节数组不应暴露可变引用。新代码优先防御性复制，并在生命周期结束且可行时清零临时密钥材料。

### `SRtpContext.java` 的专项要求

- `lastSeq`、ROC 和包认证之间必须采用“推测状态”和“提交状态”分离的设计：可在认证时推测 packet ROC，但只有认证且解密成功后才能更新已确认序列状态。
- `guessPacketRoc` 或等价逻辑不得因处理乱序的旧包而回退当前 ROC，也不得让伪造包推动 ROC。
- 加密路径同样要在成功完成报文和认证标签后提交序列状态；若上下文只允许单发送线程，应在类 Javadoc 中明确线程约束。
- RTP 头长度由固定头、CSRC count 和 Header Extension 决定，在调用 `nioBuffer` 前校验相关边界。接收时在认证和解密成功后校验 Padding 长度。
- 核对 RFC 3711 AES-CM 测试向量及与改动相关的认证、短包、直接缓冲区、CSRC、扩展头和 Padding 场景。现有用例缺少必要覆盖时，按下节约定说明拟新增的用例和原因。

## 测试与交付检查

- 可以直接运行已有测试。用户未明确要求时，不新增或修改测试用例、测试类及测试相关代码。确需补充或修改测试时，先说明原因和拟覆盖范围，获得用户明确同意后执行。
- 修复缺陷时优先通过已有测试或可重复的联调步骤复现，并在修复后复验。
- 协议编解码测试应断言精确字节序列、长度、索引和状态变化；密码学测试必须包含独立的已知答案测试。
- 测试不得依赖公网、随机端口、机器时区或执行顺序。需要随机数据时固定种子，安全随机数本身的实现测试除外。
- 生产代码改动优先运行直接相关的已有测试，提交前优先运行完整测试。仅修改文档时检查 Markdown 内容、链接和命令，按实际需要执行构建。
- 交付说明应列出修改文件、关键行为变化、已执行的验证命令和未覆盖风险，不得声称未实际执行的测试已经通过。

## 禁止事项

- 不得提交 `target/`、IDE 私有配置、日志、抓包中的敏感信息、证书私钥或真实会话密钥。
- 不得为了让测试通过而削弱认证、跳过边界校验、固定密钥/IV，或吞掉异常后继续发送数据。
- 不得在未获得明确授权时改动许可证、发布到远程仓库、创建 PR 或执行部署。
