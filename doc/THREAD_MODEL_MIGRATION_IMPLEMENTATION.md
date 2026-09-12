# 媒体线程迁移实现说明

本轮保留 `MediaPacketSender`，接通会话媒体处理、跨会话转发和密文发送链路。
Java NIO UDP 保留，没有迁移到 Netty UDP Channel，也没有修改密码学算法。

## 执行链路

```text
UDP Selector
  → 固定 webrtc-io 执行器：STUN 识别、会话查找
  → 源 Session 固定执行器：认证、解密、RTP/RTCP 解析、Producer 统计
  → Consumer 转发快照：头字段与扩展复制，payload 独立引用
  → 目标 Session 固定执行器：Consumer 改写、统计、编码、加密
  → ChannelContext.sendEncoded()
  → 固定 webrtc-io 执行器：发送最终数据报并释放
```

- `WebrtcConfig.mediaThreadCount` 配置媒体线程数，默认 CPU 核数；创建 Session 时只选择一次执行器。
- DTLS 阻塞握手使用服务管理的虚拟线程执行器，结果投递回所属 Session。
- SDP 状态更新与 Consumer 创建在所属 Session 中执行；跨会话创建先从源会话取得描述副本。
- SR/RR 使用所属执行器的周期任务，异常被记录，不中止后续周期。
- SR 时钟由 Producer 主动推送不可变快照。Consumer 生成 SR 时读取本地副本。
- PLI 回投源会话，同一生产者合并尚未处理的 PLI。未增加原项目尚未实现的 NACK 算法。

## 任务、缓冲区及过载

- 每 Session 最多接管 1024 个媒体任务，另预留 256 个控制任务位置；计数包含执行中的任务。
- 清理任务不受这两类业务额度限制，避免过载时无法移除订阅。
- UDP 入站、原控制报文出站、密文出站队列分别限制为 1024 个排队包；DTLS 输入为 256 个。
- I/O 消费任务每批最多处理 64 个包，之后让出执行器，避免某个方向持续占用 I/O 线程。
- 当前采用满队列拒绝新包的策略，不阻塞 Producer；尚未实现按音频、视频关键帧等细分优先级。
- 媒体任务成功接管后，无论执行成功、异常或因关闭跳过，都运行清理回调；拒绝时由提交方释放。
- 源解密结果在同步分发完成后释放，Consumer 快照持有自己的 payload 引用。
- Consumer 同步编码结束后释放快照，发送队列只持有独立密文。
- 非阻塞 UDP 返回未发送完整数据时记录失败并丢弃，不将返回 0 当作成功。
- 按用户选择，临时密钥数组由 GC 回收；`ByteBuf` 仍按引用计数释放。

## 路由和关闭

- `DefaultRouter` 使用同一把锁保护发布、订阅与 Binding 事务；不在锁内等待会话执行器。
- Binding 包含发布者、流、订阅者及 Consumer 创建结果；对象身份用于拒绝取消后的迟到回调。
- 创建或挂载失败会移除 Binding；取消订阅会关闭 Consumer 入口并向源会话投递移除任务。
- 端点关闭会移除房间关系、ICE 索引、传输索引和待发密文，并安排 Session 清理。
- Session 关闭立即停止接纳新任务，排队媒体仅执行清理，随后取消定时任务并移除统计、发送器等引用。
- 服务提供 `WebrtcService.stop()` / `MediaServer.stopWebrtc()`，启动时注册 JVM 关闭钩子。
- 服务先停止入站与新连接，关闭会话及 DTLS 等待，再关闭媒体执行器、发送队列、传输执行器、UDP 和信令执行器。
- 已被发送任务取出的数据报可能仍完成一次在途发送；关闭队列方法不等价于网络发送完成屏障。
- 当前停止是终止生命周期，未增加同一服务实例的重启能力。

## 主要文件

| 文件/组件 | 修改内容 |
| --- | --- |
| `WebrtcSession`、`MediaSession` | 固定执行器入口、任务额度、定时任务、发送出口、关闭 |
| `WebrtcConsumer` | RTP 快照、异步转发、源时钟本地副本、关闭 |
| `WebrtcProducer` | 源描述副本、时钟推送、异步挂载和反馈 |
| `DefaultRouter`、流接口、`RoomService` | 异步 Binding 事务及取消清理 |
| `WebrtcTransportSession`、`SrtpProcessor` | 媒体线程检查、加解密调用层的缓冲区释放 |
| `ChannelHandler`、`UdpChannel` | 有界队列、分批发送、关闭与发送失败处理 |
| `DtlsContext`、`DtlsProcessor`、`DatagramTransportImpl` | 阻塞任务隔离、关闭唤醒、异步发送字节复制 |
| `WebRtcEndpoint`、`WebrtcService`、`MediaServer`、信令启动器 | 协商状态归属及服务生命周期 |
| `WebrtcConfig` | 可配置媒体线程数 |

## 已执行验证与待验证项

已使用 jenv Java 25 和 IntelliJ IDEA 自带 Maven 执行：

```bash
JENV_VERSION=25 jenv exec "$HOME/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn" -o test
JENV_VERSION=25 jenv exec "$HOME/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn" -o -Dio.netty.leakDetection.level=paranoid test
git diff --check
```

已有 10 个测试通过，未新增或修改测试代码。这些测试覆盖现有 RTP 编解码和密码学用例，
不能证明新异步链路、关闭竞争或所有引用计数路径已经通过运行时验证。

尚未执行双浏览器持续通话、订阅取消/断开重连、慢消费者压力测试、完整链路泄漏检测，
也没有迁移前后 CPU、延迟和丢包对比数据。队列额度和媒体线程数需要结合实际负载调整。
原有协议算法及密码学实现内部的边界行为不属于本轮算法重构范围。
