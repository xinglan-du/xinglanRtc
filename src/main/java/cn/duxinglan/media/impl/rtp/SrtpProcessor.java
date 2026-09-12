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
 package cn.duxinglan.media.impl.rtp;


 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.impl.dtls.SrtpProfilesType;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpGroupPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpPacket;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.protocol.srtcp.SRtcpUtils;
 import cn.duxinglan.media.impl.context.SRtcpContext;
 import cn.duxinglan.media.impl.context.SRtpContext;
 import cn.duxinglan.media.impl.context.SrtpContextFactory;
 import cn.duxinglan.media.impl.protocol.srtp.SrtpUtils;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;

 import javax.crypto.BadPaddingException;
 import javax.crypto.IllegalBlockSizeException;
 import javax.crypto.NoSuchPaddingException;
 import javax.crypto.ShortBufferException;
 import java.security.InvalidAlgorithmParameterException;
 import java.security.InvalidKeyException;
 import java.security.NoSuchAlgorithmException;

 /**
  * SrtpProcessor 类负责处理 SRTP（Secure Real-time Transport Protocol） 和 RTCP（Real-time Transport Control Protocol）
  * 的加密与解密操作。通过与相关的上下文工厂和处理器协作，实现实时音视频流和控制协议的安全传输。
  * <p>
  * 类的主要功能包括：
  * 1. 解析接收到的 RTP 和 RTCP 数据包，并根据协议类型将其交由相应的处理逻辑。
  * 2. 对发送的 RTP 和 RTCP 数据包进行打包和加密操作。
  * 3. 通过 SRTP 或 SRTCP 上下文进行完整性认证与对称加密，确保传输的安全性。
  * 4. 通过 MediaSession 和关联的上下文完成安全通信的构建。
  * <p>
  * 此类内部封装了 SRTP 和 SRTCP 安全上下文工厂、RTP 和 RTCP 数据包处理器，以及相关的会话媒介上下文等组件。
  */
 @Slf4j
 public class SrtpProcessor {


     private SrtpContextFactory srtpContextFactory;

     private final RtpProcessor rtpProcessor;

     private final RtcpProcessor rtcpProcessor;

     private final MediaSession session;

     private final ChannelContext channelContext;


     public SrtpProcessor(ChannelContext channelContext, SrtpProfilesType srtpProfilesType, byte[] keyingMaterial, MediaSession session) throws NoSuchPaddingException, NoSuchAlgorithmException {
         this.channelContext = channelContext;
         this.srtpContextFactory = new SrtpContextFactory(srtpProfilesType, keyingMaterial);
         this.session = session;
         rtpProcessor = new RtpProcessor(session);
         rtcpProcessor = new RtcpProcessor(session);
     }

     /**
      * 在所属会话内分流受保护媒体包，借用输入缓冲区。
      * @param data 入站数据
      */
     public void receiveProcess(InboundPacket data) {
         ByteBuf buf = data.getPacket();
         if (buf.readableBytes() < 2) {
             log.warn("受保护媒体报文过短，远端地址:{}", data.getChannelContext().getRemoteAddress());
             return;
         }
         // 使用当前视图的有效起点，不假设 readerIndex 为零
         int pt = buf.getUnsignedByte(buf.readerIndex() + 1);
         if (SrtpUtils.isSrtp(pt)) {
             receiveProcessRtpPacket(data);
         } else {
             receiveProcessRtcpPacket(data);
         }
     }

     /**
      * 同步编码并加密 RTP 数据包，不接管输入包及其 payload 的引用。
      * 临时明文始终由本方法释放；成功返回的密文由调用方释放或移交发送队列。
      * 编码、上下文获取或加密异常退出时，释放本方法已经分配的缓冲区。
      *
      * @param channelContext 用于分配明文和密文缓冲区的通道上下文
      * @param rtpPacket 调用期间有效的 RTP 数据包
      * @return 完整的 SRTP 密文；底层加密抛出已处理的密码学异常时返回 null
      */
     public ByteBuf sendProcess(ChannelContext channelContext, RtpPacket rtpPacket) {
         ByteBuf decryptByteBuf = channelContext.allocateByteBuf();
         ByteBuf encryptBytebuf = null;
         boolean completed = false;
         try {
             // 将编码和上下文获取纳入清理范围，避免加密前失败泄漏临时明文
             rtpProcessor.sendProcess(rtpPacket, decryptByteBuf);
             long ssrc = rtpPacket.getSsrc();
             SRtpContext srtpContext = srtpContextFactory.getServerSrtpContext(ssrc);
             encryptBytebuf = channelContext.allocateByteBuf(
                     decryptByteBuf.readableBytes() + srtpContext.getAuthTagLength());
             srtpContext.encrypt(decryptByteBuf, encryptBytebuf);
             // 仅在完整密文和认证标签生成后将输出引用交给调用方
             completed = true;
             return encryptBytebuf;
         } catch (InvalidAlgorithmParameterException | ShortBufferException | IllegalBlockSizeException |
                  BadPaddingException | InvalidKeyException e) {
             log.error("RTP加密失败，SSRC:{}, 序列号:{}",
                     rtpPacket.getSsrc(), rtpPacket.getSequenceNumber(), e);
             return null;
         } finally {
             try {
                 decryptByteBuf.release();
             } finally {
                 // 失败输出可能包含部分密文，不返回、不发送，并释放其引用
                 if (!completed && encryptBytebuf != null) {
                     encryptBytebuf.release();
                 }
             }
         }
     }

     /**
      * 处理 RTCP（Real-time Transport Control Protocol）组包的发送和加密流程。
      * <p>
      * 首先将 RTCP 组包中的各个 RTCP 包进行序列化并写入缓冲区，
      * 然后通过 SRTP（Secure RTP）加密上下文对数据进行加密处理，
      * 最终返回包含加密数据的缓冲区。
      * 输入组包由调用方持有；临时明文始终由本方法释放。
      * 成功返回的密文由调用方释放或移交发送队列；异常退出时释放已分配的输出。
      *
      * @param channelContext  用于分配缓冲区或传输数据的通道上下文，提供网络通信的基本功能。
      * @param rtcpGroupPacket 表示 RTCP 组包的对象，包含一个或多个 RTCP 包的集合。
      * @return 完整的 SRTCP 密文；底层加密抛出已处理的密码学异常时返回 null
      */
     public ByteBuf sendProcess(ChannelContext channelContext, RtcpGroupPacket rtcpGroupPacket) {
         RtcpPacket[] rtcpPackets = rtcpGroupPacket.rtcpPackets();
         int totalLength = 0;
         for (RtcpPacket rtcpPacket : rtcpPackets) {
             totalLength += rtcpPacket.getTotalLength();
         }

         ByteBuf decryptByteBuf = channelContext.allocateByteBuf(totalLength);
         ByteBuf encryptByteBuf = null;
         boolean completed = false;
         try {
             // 编码及上下文获取也可能失败，统一纳入临时缓冲区清理范围
             rtcpProcessor.sendProcess(rtcpPackets, decryptByteBuf);
             SRtcpContext sRtcpContext = srtpContextFactory.getServerSRtcpContext(
                     SRtcpUtils.getSsrc(decryptByteBuf));
             encryptByteBuf = channelContext.allocateByteBuf(decryptByteBuf.readableBytes()
                     + SRtcpContext.S_RTCP_INDEX_LENGTH + sRtcpContext.getAuthTagLength());
             sRtcpContext.encrypt(decryptByteBuf, encryptByteBuf);
             // 完整生成密文、包索引和认证标签后才移交输出引用
             completed = true;
             return encryptByteBuf;
         } catch (InvalidAlgorithmParameterException | ShortBufferException | IllegalBlockSizeException |
                  BadPaddingException | InvalidKeyException e) {
             log.error("RTCP加密失败，远端地址:{}, 子包数量:{}",
                     channelContext.getRemoteAddress(), rtcpPackets.length, e);
             return null;
         } finally {
             try {
                 decryptByteBuf.release();
             } finally {
                 // 加密失败时输出可能不完整，释放后返回失败，禁止继续发送
                 if (!completed && encryptByteBuf != null) {
                     encryptByteBuf.release();
                 }
             }
         }
     }


     /**
      * 处理 SRTP（Secure Real-time Transport Protocol）协议的 RTP 数据包。
      *
      * @param data 表示 RTP 数据包的 {@code ByteBuf} 对象，包含加密的音视频数据。
      *             方法会从该数据包中提取 SSRC（Synchronization Source Identifier），通过 SSRC 获取解密上下文，
      *             然后对数据包进行身份验证与解密，并将解密后的数据传递给对应的 RTP 数据处理器。
      */
     private void receiveProcessRtpPacket(@NonNull InboundPacket data) {
         ByteBuf packet = data.getPacket();
         if (packet.readableBytes() < 12) {
             log.warn("SRTP固定头长度不足，长度:{}", packet.readableBytes());
             return;
         }
         long ssrc = SrtpUtils.getRtpSsrc(packet);
         SRtpContext srtpContext = srtpContextFactory.getClientSrtpContext(ssrc);
         if (packet.readableBytes() < 12 + srtpContext.getAuthTagLength()) {
             log.warn("SRTP认证字段长度不足，SSRC:{}", ssrc);
             return;
         }
         ByteBuf decrypt = null;
         try {
             decrypt = srtpContext.decrypt(packet);
             if (decrypt == null) {
                 return;
             }
             rtpProcessor.receiveProcess(data, decrypt);
         } catch (InvalidAlgorithmParameterException | ShortBufferException | IllegalBlockSizeException |
                  BadPaddingException | InvalidKeyException e) {
             log.warn("SRTP解密失败，SSRC:{}", ssrc, e);
         } finally {
             // 消费者异步入口已 retain 所需 payload，源解密缓冲区可立即释放
             if (decrypt != null) decrypt.release();
         }


     }


     /**
      * 处理 RTCP（Real-time Transport Control Protocol）协议的数据包。
      *
      * @param data 表示 RTCP 数据包的 {@code ByteBuf} 对象，包含加密的控制信息。
      *             方法会从该数据包中提取 SSRC（Synchronization Source Identifier），
      *             通过 SSRC 获取解密上下文，对数据包进行身份验证与解密，
      *             并将解密后的数据传递给对应的 RTCP 数据处理器进行处理。
      */
     private void receiveProcessRtcpPacket(InboundPacket data) {
         ByteBuf packet = data.getPacket();
         if (packet.readableBytes() < SRtcpContext.S_RTCP_HEADER_LENGTH) {
             log.warn("SRTCP固定头长度不足，长度:{}", packet.readableBytes());
             return;
         }
         long ssrc = SRtcpUtils.getSsrc(packet);
         SRtcpContext sRtcpContext = srtpContextFactory.getClientSrtcpContext(ssrc);
         if (packet.readableBytes() < SRtcpContext.S_RTCP_HEADER_LENGTH
                 + SRtcpContext.S_RTCP_INDEX_LENGTH + sRtcpContext.getAuthTagLength()) {
             log.warn("SRTCP认证字段长度不足，SSRC:{}", ssrc);
             return;
         }
         if (sRtcpContext.contrastAuthTag(packet)) {
             ByteBuf decrypt = null;
             try {
                 decrypt = sRtcpContext.decrypt(packet);
                 rtcpProcessor.process(decrypt);
             } catch (InvalidAlgorithmParameterException | ShortBufferException | IllegalBlockSizeException |
                      BadPaddingException | InvalidKeyException e) {
                 log.warn("SRTCP解密失败，SSRC:{}", ssrc, e);
             } finally {
                 // RTCP 在当前调用内处理，跨会话只传递不依赖该缓冲区的快照和反馈
                 if (decrypt != null) decrypt.release();
             }
         }
     }


 }
