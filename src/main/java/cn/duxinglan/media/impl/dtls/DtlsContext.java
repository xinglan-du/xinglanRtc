 /*
  * 版权所有 (c) 2025 www.duxinglan.cn
  *
  * 项目名称：xinglanRtc
  *
  * 本文件属于 xinglanRtc 项目的一部分。
  *
  * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
  * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
  * 收费运维、收费技术支持等行为。
  *
  * 详情请参阅项目根目录下的 LICENSE 文件。
  */
 package cn.duxinglan.media.impl.dtls;

 import lombok.extern.slf4j.Slf4j;
 import org.bouncycastle.tls.DTLSServerProtocol;
 import org.bouncycastle.tls.DTLSTransport;

 import java.io.IOException;
 import java.util.concurrent.Executor;
 import java.util.concurrent.RejectedExecutionException;

 /**
  * 表示一个 DTLS（Datagram Transport Layer Security）上下文，
  * 用于管理 DTLS 握手、状态和传输数据的处理逻辑。
  */
 @Slf4j
 public class DtlsContext {


     private final DTLSServerProtocol protocol;

     private final TlsServer tlsServer;

     private final DatagramTransportImpl datagramTransport;

     /** 跨握手线程可见的状态；启动由所属 Session 串行触发。 */
     private volatile DtlsState state = DtlsState.INIT;
     /** 永久关闭门闩，关闭后不再发布握手成功。 */
     private volatile boolean closed;
     /** 服务管理的阻塞握手执行器，不使用媒体线程执行 accept。 */
     private final Executor handshakeExecutor;


     private DTLSTransport dtlsTransport;


     private final DtlsShakeHandsCallback dtlsShakeHandsCallback;

     /**
      * 创建独立的 DTLS 协议状态。
      * @param dtlsEvent 出站消息入口
      * @param keyMaterial 证书材料
      * @param dtlsShakeHandsCallback 握手结果入口
      * @param handshakeExecutor 阻塞握手执行器
      */
     public DtlsContext(DtlsEvent dtlsEvent, DTLSKeyMaterial keyMaterial,
                        DtlsShakeHandsCallback dtlsShakeHandsCallback, Executor handshakeExecutor) {
         this.handshakeExecutor = handshakeExecutor;
         this.dtlsShakeHandsCallback = dtlsShakeHandsCallback;
         this.protocol = new DTLSServerProtocol();
         this.tlsServer = new TlsServer(keyMaterial, dtlsShakeHandsCallback);
         this.datagramTransport = new DatagramTransportImpl(dtlsEvent);
     }

     /**
      * 处理接收到的 DTLS 数据包，如果当前 DTLS 会话未启动，将尝试启动 DTLS 握手。
      * 已关闭会话丢弃输入，阻塞握手只在服务提供的独立执行器中运行。
      *
      * @param msg 表示接收到的 DTLS 数据包，以字节数组形式传入
      * @throws IOException 底层数据交互失败时抛出（保留接口约定）
      */
     public void processData(byte[] msg) throws IOException {
         if (closed) {
             log.debug("忽略已关闭DTLS会话数据");
             return;
         }
         datagramTransport.offerPacket(msg);
         // 如果还没握手，则尝试启动握手
         if (state == DtlsState.INIT) {
             state = DtlsState.HANDSHAKING;
             try {
                 handshakeExecutor.execute(() -> {
                     try {
                         log.debug("开始 DTLS 握手");
                         dtlsTransport = protocol.accept(tlsServer, datagramTransport);
                         if (closed) return;
                         state = DtlsState.CONNECTED;
                         log.debug("DTLS 握手完成");
                     } catch (Exception e) {
                         state = DtlsState.FAILED;
                         log.error("握手失败", e);
                         try {
                             datagramTransport.close();
                         } catch (IOException ioException) {
                             log.warn("关闭 DatagramTransport 失败", ioException);
                         }
                     } finally {
                         if (!closed) dtlsShakeHandsCallback.onConnected(state);
                     }
                 });
             } catch (RejectedExecutionException e) {
                 log.warn("DTLS握手调度被拒绝", e);
                 state = DtlsState.FAILED;
                 close();
             }
         }
     }

     /** 关闭输入队列并唤醒握手等待，实际协议退出由握手线程完成。 */
     public void close() {
         closed = true;
         state = DtlsState.CLOSED;
         try {
             datagramTransport.close();
         } catch (IOException e) {
             log.warn("关闭DTLS输入失败", e);
         }
     }

     /**
      * 表示 DTLS（Datagram Transport Layer Security）的状态枚举类。
      * 用于描述一个 DTLS 会话的生命周期，由初始状态到连接关闭的所有阶段。
      */
     public enum DtlsState {
         INIT, HANDSHAKING, CONNECTED, FAILED, CLOSED
     }

     /**
      * 表示一个 DTLS（Datagram Transport Layer Security）事件接口，用于处理 DTLS 会话期间生成的输出数据包。
      * 实现该接口的类需要定义当有输出数据包生成时的处理逻辑。
      */
     public interface DtlsEvent {

         void onMessage(DtlsOutputPacket dtlsOutputPacket);
     }

     /**
      * 用于处理 DTLS（Datagram Transport Layer Security）握手过程的回调接口。
      * 此接口定义了两个方法，分别用于通知握手完成以及连接状态改变。
      * <p>
      * 实现该接口的类需要根据应用场景定义具体的处理逻辑，例如在握手完成后初始化
      * SRTP（安全实时传输协议）会话，或根据 DTLS 状态的变化进行必要的处理。
      */
     public interface DtlsShakeHandsCallback {

         /**
          * 通知 DTLS 握手已完成。
          * <p>
          * 该方法在 DTLS 握手完成后被调用，用于通知状态变更或处理后续逻辑。
          *
          * @param srtpProfilesType SRTP 配置类型，用于定义加密和认证算法的参数。
          * @param keyingMaterial   用于 SRTP 加密的密钥材料，包含加密和认证的必要信息。
          */
         void notifyHandshakeComplete(SrtpProfilesType srtpProfilesType, byte[] keyingMaterial);

         /**
          * 通知 DTLS（Datagram Transport Layer Security）连接状态变化的回调方法。
          * <p>
          * 当 DTLS 连接状态发生变化时，该方法会被调用，用于处理相应的逻辑。例如：
          * - 连接已成功建立（CONNECTED）
          * - 握手期间（HANDSHAKING）
          * - 连接失败（FAILED）
          * - 连接关闭（CLOSED）
          *
          * @param state 当前的 DTLS 连接状态，取值为 {@link DtlsState} 枚举中的一个：
          *              - INIT：初始状态，尚未开始握手。
          *              - HANDSHAKING：正在进行 DTLS 握手。
          *              - CONNECTED：DTLS 会话成功建立。
          *              - FAILED：DTLS 握手失败或通信中断。
          *              - CLOSED：DTLS 会话被关闭。
          */
         void onConnected(DtlsState state);
     }
 }
