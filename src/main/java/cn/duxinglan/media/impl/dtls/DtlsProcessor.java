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


 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.impl.TransportContext;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;

 import java.io.IOException;
 import java.util.concurrent.Executor;

 /** 将 DTLS 数据复制到握手队列，阻塞协议运行由独立执行器承载。 */
 @Slf4j
 public class DtlsProcessor implements DtlsContext.DtlsEvent {

     private ChannelContext channelContext;

     private volatile DtlsContext dtlsContext;


     /** 独立于媒体执行器的阻塞握手执行器。 */
     private final Executor handshakeExecutor;

     /**
      * 创建 DTLS 数据适配器。
      * @param handshakeExecutor 服务管理的握手执行器
      */
     public DtlsProcessor(Executor handshakeExecutor) {
         this.handshakeExecutor = handshakeExecutor;
     }

     /** 关闭握手输入并唤醒阻塞等待，不阻塞媒体线程。 */
     public void close() {
         if (dtlsContext != null) dtlsContext.close();
     }


     public void receiveProcess(InboundPacket data) {
         if (dtlsContext == null) {
             return;
         }
         ByteBuf buf = data.getPacket();
         int readable = buf.readableBytes();
         byte[] bytes = new byte[readable];
         buf.getBytes(buf.readerIndex(), bytes);
         //DTLS直接使用bc库
         try {
             dtlsContext.processData(bytes);
         } catch (IOException e) {
             log.error(e.getMessage(), e);
         }
     }

     /**
      * 初始化 DTLS 握手上下文。
      * @param transportContext 证书及会话上下文
      * @param channelContext 远端通道
      * @param dtlsShakeHandsCallback 异步握手结果入口
      */
     public void setTransportContext(@NonNull TransportContext transportContext, @NonNull ChannelContext channelContext, DtlsContext.DtlsShakeHandsCallback dtlsShakeHandsCallback) {
         this.channelContext = channelContext;
         this.dtlsContext = new DtlsContext(this, transportContext.getDtlsKeyMaterial(), dtlsShakeHandsCallback, handshakeExecutor);
     }

     @Override
     public void onMessage(DtlsOutputPacket dtlsOutputPacket) {
         channelContext.send(dtlsOutputPacket);
     }


     public ByteBuf sendProcess(ChannelContext channelContext, DtlsOutputPacket dtlsOutputPacket) {
         int totalLength = dtlsOutputPacket.getTotalLength();
         ByteBuf byteBuf = channelContext.allocateByteBuf(totalLength);
         dtlsOutputPacket.writeTo(byteBuf);
         return byteBuf;
     }

 }
