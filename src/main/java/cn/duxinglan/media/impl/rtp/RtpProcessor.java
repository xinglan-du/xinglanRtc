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


 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtensionUtils;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import io.netty.buffer.ByteBuf;
 import io.netty.buffer.ByteBufUtil;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;
 import org.jspecify.annotations.Nullable;

 import java.util.ArrayList;
 import java.util.List;

 /**
  * 负责 RTP 报文的解析、序列化以及与媒体会话之间的数据传递。
  */
 @Slf4j
 public class RtpProcessor {

     /**
      * 接收解析后 RTP 报文的媒体会话。
      */
     private final MediaSession session;

     /**
      * 创建 RTP 处理器。
      *
      * @param session 接收 RTP 报文的媒体会话
      */
     public RtpProcessor(MediaSession session) {
         this.session = session;
     }

     /**
      * 解析并向媒体会话传递一个已解密的 RTP 报文。
      * 输入缓冲区的 {@code readerIndex} 在方法返回后保持不变。
      *
      * @param data    原始入站报文及通道信息
      * @param decrypt 已解密的 RTP 数据缓冲区
      */
     public void receiveProcess(@NonNull InboundPacket data, ByteBuf decrypt) {
         RtpPacket rtpPacket = parseBytebufToRtpPacket(decrypt);
         if (rtpPacket == null) {
             return;
         }
         ChannelInRtpPacket channelInRtpPacket = new ChannelInRtpPacket();
         channelInRtpPacket.setRtpPacket(rtpPacket);
         channelInRtpPacket.setInboundPacket(data);
         session.onRtpPacket(channelInRtpPacket);
     }

     /**
      * 按 RFC 3550 的字段顺序将 RTP 报文写入目标缓冲区。
      * 该方法不修改 RTP payload 的读索引；目标缓冲区的写索引会推进到报文末尾。
      *
      * @param rtpPacket 待序列化的 RTP 报文
      * @param buffer    接收序列化结果的目标缓冲区
      * @throws IllegalArgumentException CSRC 数量或 Header Extension 元素无法按 RTP 规范编码时抛出
      */
     public void sendProcess(RtpPacket rtpPacket, ByteBuf buffer) {
         List<Long> csrcList = rtpPacket.getCsrcList();
         int csrcCount = csrcList.size();
         RtpExtension rtpExtension = rtpPacket.getRtpExtension();
         int extensionFlag;
         byte[] extensionData = null;
         if (rtpExtension == null) {
             extensionFlag = 0;
         }else {
             extensionFlag = 1;
             extensionData = RtpExtensionUtils.encodeData(rtpExtension);
         }

         byte one = (byte) ((rtpPacket.getVersion() & 0x03) << 6
                 | (rtpPacket.getPadding() & 0x01) << 5
                 | (extensionFlag & 0x01) << 4
                 | (csrcCount & 0x0F));
         byte two = (byte) (((rtpPacket.getMarker() & 0x01) << 7) | (rtpPacket.getPayloadType() & 0x7F));
         buffer.writeByte(one);
         buffer.writeByte(two);
         buffer.writeShort(rtpPacket.getSequenceNumber());
         buffer.writeInt((int) (rtpPacket.getTimestamp() & 0xFFFFFFFFL));
         buffer.writeInt((int) (rtpPacket.getSsrc() & 0xFFFFFFFFL));

         // CSRC 列表紧跟固定 RTP 头，每个标识符按网络字节序写入 32 位无符号值
         for (long csrc : csrcList) {
             buffer.writeInt((int) csrc);
         }

         // 发送时从结构化扩展元素重新编码，不复用上行报文中的原始扩展字节
         if (rtpExtension != null) {
             buffer.writeShort(rtpExtension.getProfileType().getProfile());
             buffer.writeShort(extensionData.length / 4);
             buffer.writeBytes(extensionData);
         }

         ByteBuf payload = rtpPacket.getPayload().slice();
         buffer.writeBytes(payload);
     }

     /**
      * 将给定的 {@link ByteBuf} 对象解析为一个 {@link RtpPacket} 对象。
      * 该方法从输入的字节缓冲区中读取数据，提取 RTP 报文的各个字段，并构造一个 {@link RtpPacket} 对象。
      * CSRC 和 Header Extension 会解析为结构化字段，不保留上行扩展数据的原始编码。
      *
      * @param byteBuf 待解析的字节缓冲区 {@link ByteBuf}，其中包含一个完整的 RTP 数据包的数据。
      * @return 解析成功时返回 RTP 报文，扩展长度非法时返回 {@code null}
      */
     public @Nullable RtpPacket parseBytebufToRtpPacket(ByteBuf byteBuf) {

         if (log.isTraceEnabled()) {
             log.trace("{}", ByteBufUtil.prettyHexDump(byteBuf));
         }

         byteBuf.markReaderIndex();
         if (byteBuf.readableBytes() < 12) {
             log.warn("RTP报文长度不足，实际长度:{}", byteBuf.readableBytes());
             byteBuf.resetReaderIndex();
             return null;
         }
         //读取第一个字节，拆分成 version padding extension csrcCount
         byte versionAndPaddingAndExtensionAndeCC = byteBuf.readByte();
         byte version = (byte) ((versionAndPaddingAndExtensionAndeCC >> 6) & 0x03);  // 高 2 bit
         byte padding = (byte) ((versionAndPaddingAndExtensionAndeCC >> 5) & 0x01);  // 第 3 bit
         byte extension = (byte) ((versionAndPaddingAndExtensionAndeCC >> 4) & 0x01); // 第 4 bit
         byte csrcCount = (byte) (versionAndPaddingAndExtensionAndeCC & 0x0F);
         byte markerAndPayloadType = byteBuf.readByte();
         byte marker = (byte) ((markerAndPayloadType >> 7) & 0x01);
         int payloadType = (byte) (markerAndPayloadType & 0x7f);
         int sequenceNumber = byteBuf.readUnsignedShort();
         long timestamp = byteBuf.readUnsignedInt();
         long ssrc = byteBuf.readUnsignedInt();

         int csrcDataLength = Byte.toUnsignedInt(csrcCount) * 4;
         if (byteBuf.readableBytes() < csrcDataLength) {
             log.warn("RTP CSRC列表长度不足，声明数量:{},剩余长度:{}", csrcCount, byteBuf.readableBytes());
             byteBuf.resetReaderIndex();
             return null;
         }

         List<Long> csrcList = new ArrayList<>(Byte.toUnsignedInt(csrcCount));
         for (int i = 0; i < Byte.toUnsignedInt(csrcCount); i++) {
             csrcList.add(byteBuf.readUnsignedInt());
         }

         RtpExtension rtpExtension = null;
         if (extension == 1) {
             rtpExtension = parseExtension(byteBuf);
             if (rtpExtension == null) {
                 byteBuf.resetReaderIndex();
                 return null;
             }
         }

         RtpPacket rtpPacket = new RtpPacket();
         rtpPacket.setVersion(version);
         rtpPacket.setPadding(padding);
         rtpPacket.setExtension(extension);
         rtpPacket.setCsrcCount(csrcCount);

         rtpPacket.setMarker(marker);
         rtpPacket.setPayloadType(payloadType);
         rtpPacket.setSequenceNumber(sequenceNumber);
         rtpPacket.setSsrc(ssrc);
         rtpPacket.setTimestamp(timestamp);
         rtpPacket.getCsrcList().addAll(csrcList);
         if (rtpExtension != null) {
             rtpPacket.addExtension(rtpExtension);
         }


         ByteBuf payload = byteBuf.readSlice(byteBuf.readableBytes());
         rtpPacket.setPayload(payload);

         byteBuf.resetReaderIndex();
         return rtpPacket;
     }

     /**
      * 读取 RTP Header Extension 块，并将扩展数据解析为独立元素。
      *
      * @param byteBuf 当前 {@code readerIndex} 指向扩展 profile 的 RTP 缓冲区
      * @return 解析后的扩展块；长度不足或声明长度超过剩余数据时返回 {@code null}
      */
     private @Nullable RtpExtension parseExtension(ByteBuf byteBuf) {
         if (byteBuf.readableBytes() < 4) {
             log.warn("RTP扩展头长度不足，剩余长度:{}", byteBuf.readableBytes());
             return null;
         }
         int profile = byteBuf.readUnsignedShort();
         int lengthInWords = byteBuf.readUnsignedShort();
         int extensionDataLength = lengthInWords * 4;
         if (byteBuf.readableBytes() < extensionDataLength) {
             log.warn("RTP扩展数据长度不足，profile:0x{},声明长度:{},剩余长度:{}",
                     Integer.toHexString(profile), extensionDataLength, byteBuf.readableBytes());
             return null;
         }

         ByteBuf extensionData = byteBuf.readSlice(extensionDataLength);
         if (log.isTraceEnabled()) {
             log.trace("解析RTP扩展，profile:0x{},wordCount:{}", Integer.toHexString(profile), lengthInWords);
         }
         try {
             return new RtpExtension(profile, extensionData);
         } catch (IllegalArgumentException e) {
             log.warn("RTP扩展profile不受支持，profile:0x{}", Integer.toHexString(profile), e);
             return null;
         }
     }
 }
