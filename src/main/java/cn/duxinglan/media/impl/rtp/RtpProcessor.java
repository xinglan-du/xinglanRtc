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
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import io.netty.buffer.ByteBuf;
 import io.netty.buffer.ByteBufUtil;
 import io.netty.util.internal.StringUtil;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;

 @Slf4j
 public class RtpProcessor {

     private final MediaSession session;

     public RtpProcessor(MediaSession session) {
         this.session = session;
     }

     public void receiveProcess(@NonNull InboundPacket data, ByteBuf decrypt) {
         RtpPacket rtpPacket = parseBytebufToRtpPacket(decrypt);
         ChannelInRtpPacket channelInRtpPacket = new ChannelInRtpPacket();
         channelInRtpPacket.setRtpPacket(rtpPacket);
         channelInRtpPacket.setInboundPacket(data);
         session.onRtpPacket(channelInRtpPacket);
     }

     public void sendProcess(RtpPacket rtpPacket, ByteBuf buffer) {
         byte one = (byte) ((rtpPacket.getVersion() & 0x03) << 6 | (rtpPacket.getPadding() & 0x01) << 5 | (rtpPacket.getExtension() & 0x01) << 4 | (rtpPacket.getCsrcCount() & 0x0F));
         byte two = (byte) (((rtpPacket.getMarker() & 0x01) << 7) | (rtpPacket.getPayloadType() & 0x7F));
         buffer.writeByte(one);
         buffer.writeByte(two);
         buffer.writeShort(rtpPacket.getSequenceNumber());
         buffer.writeInt((int) (rtpPacket.getTimestamp() & 0xFFFFFFFFL));
         buffer.writeInt((int) (rtpPacket.getSsrc() & 0xFFFFFFFFL));
//        buffer.writeInt((int) (rtpPackage.getSsrc() & 0xFFFFFFFFL));
         ByteBuf payload = rtpPacket.getPayload().slice();
         buffer.writeBytes(payload);

     }

     /**
      * 将给定的 {@link ByteBuf} 对象解析为一个 {@link RtpPacket} 对象。
      * 该方法从输入的字节缓冲区中读取数据，提取 RTP 报文的各个字段，并构造一个 {@link RtpPacket} 对象。
      * 如果 RTP 数据包包含扩展字段或 CSRC 列表，会抛出 {@link UnsupportedOperationException} 异常，因为当前版本不支持处理这些功能。
      *
      * @param byteBuf 待解析的字节缓冲区 {@link ByteBuf}，其中包含一个完整的 RTP 数据包的数据。
      * @return 一个解析后的 {@link RtpPacket} 对象，包含从输入数据中提取的所有 RTP 信息。
      * @throws UnsupportedOperationException 如果 RTP 数据包包含扩展字段或 CSRC 列表，当前方法将抛出该异常。
      */
     public RtpPacket parseBytebufToRtpPacket(ByteBuf byteBuf) {

         if (log.isTraceEnabled()) {
             log.trace("{}", ByteBufUtil.prettyHexDump(byteBuf));
         }

         byteBuf.markReaderIndex();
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

         if (csrcCount != 0) {
             throw new UnsupportedOperationException(
                     "暂时不支持CSRC");
         }

         if (extension == 1) {
             parseExtension(byteBuf);
         }


         ByteBuf payload = byteBuf.readSlice(byteBuf.readableBytes());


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
         rtpPacket.setPayload(payload);

         byteBuf.resetReaderIndex();
         return rtpPacket;
     }

     private void parseExtension(ByteBuf byteBuf) {
         int i = byteBuf.readUnsignedShort();
         int i1 = byteBuf.readUnsignedShort();
         log.info("profile:{},length:{}", StringUtil.byteToHexString(i), StringUtil.byteToHexString(i1));
     }
 }
