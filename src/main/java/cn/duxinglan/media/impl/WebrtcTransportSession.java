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
 package cn.duxinglan.media.impl;


 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.core.transport.IMediaProcessor;
 import cn.duxinglan.media.core.transport.MediaPacketSender;
 import cn.duxinglan.media.impl.dtls.DtlsContext;
 import cn.duxinglan.media.impl.dtls.DtlsOutputPacket;
 import cn.duxinglan.media.impl.dtls.DtlsProcessor;
 import cn.duxinglan.media.impl.dtls.SrtpProfilesType;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpGroupPacket;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.rtp.SrtpProcessor;
 import cn.duxinglan.media.transport.udp.BasePacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import cn.duxinglan.media.transport.udp.OutboundPacket;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;

 import javax.crypto.NoSuchPaddingException;
 import java.net.InetSocketAddress;
 import java.security.NoSuchAlgorithmException;
 import java.util.concurrent.Executor;

 /**
  * 管理 WebRTC 传输的 DTLS 握手衔接及 SRTP/SRTCP 收发处理。
  * 入站任务和密钥安装投递到所属 Session；sendMediaPacket 必须由该 Session 执行器调用。
  * 媒体编码与密码学上下文只允许在所属会话执行器中使用；DTLS 阻塞握手使用独立执行器。
  */
 @Slf4j
 public class WebrtcTransportSession implements IMediaProcessor<InboundPacket, OutboundPacket>, DtlsContext.DtlsShakeHandsCallback, MediaPacketSender {


     private final DtlsProcessor dtlsProcessor;

     private final ChannelContext channelContext;

     private final TransportContext transportContext;

     /** 会话执行器内安装和使用的媒体密码学处理器。 */
     private SrtpProcessor srtpProcessor;
     /** 传输关闭门闩，阻止握手线程迟到回调和发送。 */
     private volatile boolean closed;

     /**
      * 创建传输实例，阻塞握手由服务提供的执行器承载。
      * @param channelContext 远端通道
      * @param transportContext 已认证的会话上下文
      * @param handshakeExecutor 阻塞握手执行器
      */
     public WebrtcTransportSession(ChannelContext channelContext, TransportContext transportContext,
                                   Executor handshakeExecutor) {
         log.info("创建WebrtcTransportSession对象，远端地址为：{}", channelContext.getRemoteAddress());
         this.channelContext = channelContext;
         this.transportContext = transportContext;
         this.dtlsProcessor = new DtlsProcessor(handshakeExecutor);
         this.transportContext.getSession().addChannelContext(channelContext);
         dtlsProcessor.setTransportContext(transportContext, channelContext, this);

     }

     /**
      * 将入站数据异步投递到所属会话。
      * 本方法不消费或释放调用方持有的原始引用，也不修改其缓冲区索引。
      * 内部取得独立引用，并在处理完成或提交失败时释放。
      *
      * @param data 调用期间仍然有效的原始入站数据
      * @return 是否成功提交，不代表报文处理成功
      */
     public boolean submitInboundPacket(InboundPacket data) {
         // 保留网络收包时刻，避免将排队时间误作为实际到达时间
         InboundPacket retainedPacket = new InboundPacket(
                 data.getChannelContext(),
                 data.getArrivalTimeNs(),
                 data.getPacket().retainedDuplicate()
         );

         boolean submitted = false;
         try {
             submitted = transportContext.getSession().executePacketTask(
                     "处理入站数据", () -> {
                         if (!closed) receiveProcess(retainedPacket);
                     }, retainedPacket::release);
             return submitted;
         } finally {
             // 未成功移交给执行器时，由提交方回收新增引用
             if (!submitted) {
                 retainedPacket.release();
             }
         }
     }

     /**
      * 在所属会话执行器内同步处理入站数据，借用输入引用。
      * @param data 调用期间有效的入站数据
      */
     public void receiveProcess(@NonNull InboundPacket data) {
         if (closed || transportContext.getSession().isClosed()) return;
         if (!transportContext.getSession().inMediaThread()) {
             log.error("拒绝跨线程入站处理，sessionId:{}", transportContext.getSession().getSessionId());
             return;
         }
         ByteBuf buf = data.getPacket();
         InetSocketAddress remoteAddress = data.getChannelContext().getRemoteAddress();

         if (!buf.isReadable()) {
             log.warn("忽略空入站数据，远端地址:{}", remoteAddress);
             return;
         }
         int firstByte = buf.getUnsignedByte(buf.readerIndex());

         if ((firstByte & 0xC0) == 0x80) {
             // 下游协议分流至少需要读取前两个字节
             if (buf.readableBytes() < 2) {
                 log.warn("媒体报文长度不足，远端地址:{}", remoteAddress);
                 return;
             }

             // 媒体包可能先于密钥安装任务到达，此时直接丢弃，等待后续报文
             if (srtpProcessor == null) {
                 log.debug("SRTP尚未就绪，丢弃媒体报文，远端地址:{}", remoteAddress);
                 return;
             }

             srtpProcessor.receiveProcess(data);
         } else if (firstByte >= 20 && firstByte <= 63) {
             dtlsProcessor.receiveProcess(data);
         } else {
             log.warn("未知入站数据类型，首字节:{}, 远端地址:{}",
                     firstByte, remoteAddress);
         }
     }

     /**
      * 在所属 Session 执行器中同步编码并提交数据报，本方法不额外调度任务。
      * 输入包及其缓冲区由调用方持有，必须在调用期间有效，本方法不 retain 或释放输入。
      * 正常返回后发送队列只依赖独立的编码结果，不再依赖输入包。
      * 输出缓冲区成功移交后由队列释放；提交失败或抛出异常时由本方法释放。
      *
      * @param packet 调用期间有效的待编码数据包
      */
     @Override
     public void sendMediaPacket(BasePacket packet) {
         if (closed || transportContext.getSession().isClosed()) return;
         if (!transportContext.getSession().inMediaThread()) {
             log.error("拒绝跨线程媒体加密，sessionId:{}", transportContext.getSession().getSessionId());
             return;
         }
         ByteBuf encoded = sendProcess(new OutboundPacket(
                 channelContext.getRemoteAddress(),
                 packet,
                 channelContext
         ));

         if (encoded == null) {
             return;
         }

         boolean transferred = false;
         try {
             // 成功后由 UDP 发送队列接管密文缓冲区
             transferred = channelContext.sendEncoded(encoded);
         } finally {
             if (!transferred) {
                 // 队列未接管输出引用，拒绝或提交异常时由当前方法回收
                 encoded.release();
             }
         }
     }


     /**
      * 同步编码出站包，媒体类型只允许由所属会话调用；返回输出引用归调用方。
      * @param data 待编码数据包
      * @return 完整输出或安全失败结果
      */
     @Override
     public ByteBuf sendProcess(@NonNull OutboundPacket data) {
         if (closed || transportContext.getSession().isClosed()) return null;
         BasePacket packet = data.packet();
         if (packet instanceof DtlsOutputPacket dtlsOutputPacket) {
             return dtlsProcessor.sendProcess(data.channelContext(), dtlsOutputPacket);
         }
         if (!transportContext.getSession().inMediaThread()) {
             log.error("旧发送链试图跨线程加密，sessionId:{}", transportContext.getSession().getSessionId());
             return null;
         }
         if (srtpProcessor != null) {
             if (packet instanceof RtpPacket rtpPacket) {
                 return srtpProcessor.sendProcess(data.channelContext(), rtpPacket);
             } else if (packet instanceof RtcpGroupPacket rtcpGroupPacket) {
                 return srtpProcessor.sendProcess(data.channelContext(), rtcpGroupPacket);
             }
         }

         return null;
     }


     /**
      * 将握手导出的密钥材料投递到所属会话，并初始化 SRTP 处理器。
      * 不保留或修改调用方传入的密钥数组，内部副本不再被引用后由 GC 回收。
      *
      * @param srtpProfilesType 握手协商的 SRTP 配置
      * @param keyingMaterial   握手导出的密钥材料
      */
     @Override
     public void notifyHandshakeComplete(
             SrtpProfilesType srtpProfilesType,
             byte[] keyingMaterial
     ) {
         if (srtpProfilesType == null || keyingMaterial == null) {
             log.warn("无法初始化SRTP，配置或密钥材料缺失，sessionId:{}", transportContext.getSession().getSessionId());
             return;
         }

         int expectedLength = 2 * (
                 srtpProfilesType.encKeyLength + srtpProfilesType.saltKeyLength
         );
         if (keyingMaterial.length != expectedLength) {
             log.warn("无法初始化SRTP，密钥材料长度不匹配，sessionId:{}", transportContext.getSession().getSessionId());
             return;
         }

         // 异步任务拥有自己的副本，避免依赖回调参数的后续生命周期
         byte[] materialCopy = keyingMaterial.clone();
         transportContext.getSession().executeMediaTask(
                 "初始化SRTP",
                 () -> {
                     try {
                         // 同一传输实例不重复安装密钥，避免重置现有包序号状态
                         if (closed || transportContext.getSession().isClosed()) return;
                         if (srtpProcessor != null) {
                             log.warn("忽略重复SRTP初始化，sessionId:{}", transportContext.getSession().getSessionId());
                             return;
                         }

                         srtpProcessor = new SrtpProcessor(channelContext, srtpProfilesType, materialCopy, transportContext.getSession());

                         log.info("SRTP处理器初始化完成，sessionId:{}", transportContext.getSession().getSessionId());
                     } catch (NoSuchPaddingException | NoSuchAlgorithmException e) {
                         log.error("SRTP处理器初始化失败，sessionId:{}", transportContext.getSession().getSessionId(), e);
                     }
                 }
         );
     }

     /**
      * 将握手状态通知投递回所属会话，丢弃关闭后的迟到通知。
      * @param state 握手结果
      */
     @Override
     public void onConnected(DtlsContext.DtlsState state) {
         transportContext.getSession().executeMediaTask("DTLS状态变更", () -> {
             if (closed || transportContext.getSession().isClosed()) return;
             if (state == DtlsContext.DtlsState.CONNECTED) {
                 log.info("DTLS认证完成，sessionId:{}", transportContext.getSession().getSessionId());
             } else if (state == DtlsContext.DtlsState.FAILED) {
                 close();
             }
         });
     }

     /** 停止传输及阻塞握手等待，后续媒体任务通过关闭门闩丢弃。 */
     public void close() {
         closed = true;
         dtlsProcessor.close();
         transportContext.getSession().removeChannelContext(channelContext);
     }

     /** @return 此传输所属会话标识 */
     public String getSessionId() { return transportContext.getSession().getSessionId(); }
 }
