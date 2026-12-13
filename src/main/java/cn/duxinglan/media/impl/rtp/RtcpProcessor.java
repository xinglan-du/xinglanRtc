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
 import cn.duxinglan.media.impl.protocol.rtcp.*;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import java.nio.charset.StandardCharsets;
 import java.util.List;

 /** 解析入站 RTCP 并将出站报告与反馈编码为复合报文。 */
 @Slf4j
 public class RtcpProcessor {

     private final MediaSession session;

     public RtcpProcessor(MediaSession session) {
         this.session = session;
     }

     public void process(ByteBuf decrypt) {
         List<RtcpPacket> rtcpPackets = RtcpFactory.packetsSRtcpToRtcp(decrypt);
         session.onRtcpPacket(rtcpPackets);
     }

     public void sendProcess(RtcpPacket[] rtcpPackets, ByteBuf byteBuf) {
         for (RtcpPacket rtcpPacket : rtcpPackets) {
             if (rtcpPacket instanceof SenderReportRtcpPacket senderReportRtcpPacket) {
                 parseSenderReport(senderReportRtcpPacket, byteBuf);
             } else if (rtcpPacket instanceof SdesRtcpPacket sdesRtcpPacket) {
                 parseSdes(sdesRtcpPacket, byteBuf);
             } else if (rtcpPacket instanceof PsFbRtcpPacket psFbRtcpPacket) {
                 parsePsFb(psFbRtcpPacket, byteBuf);
             } else if (rtcpPacket instanceof ReceiverReportRtcpPacket receiverReportRtcpPacket) {
                 parseReceiverReport(receiverReportRtcpPacket, byteBuf);
//                log.info("当前线程id:{},发送RR：{}", Thread.currentThread().getId(), rtcpPacket);
             }
         }
     }


     private void parseReceiverReport(ReceiverReportRtcpPacket receiverReportRtcpPacket, ByteBuf byteBuf) {
         byte one = (byte) ((receiverReportRtcpPacket.getVersion() & 0x03) << 6 | (receiverReportRtcpPacket.getPadding() & 0x01) << 5 | (receiverReportRtcpPacket.getRc() & 0x1F));
         byteBuf.writeByte(one);
         byteBuf.writeByte(receiverReportRtcpPacket.getPayloadType());
         byteBuf.writeShort(receiverReportRtcpPacket.getLength());
         byteBuf.writeInt((int) (receiverReportRtcpPacket.getSsrc() & 0xFFFFFFFFL));
         List<ReceiverReportBlock> receiverReportBlocks = receiverReportRtcpPacket.getReceiverReportBlocks();
         for (ReceiverReportBlock receiverReportBlock : receiverReportBlocks) {
             byteBuf.writeInt((int) (receiverReportBlock.getSourceSsrc() & 0xFFFFFFFFL));
             byteBuf.writeByte(receiverReportBlock.getFractionLost());
             byteBuf.writeMedium((int) (receiverReportBlock.getLost() & 0x00FFFFFF));
             byteBuf.writeInt((int) (receiverReportBlock.getExtHighestSeq() & 0xFFFFFFFFL));
             byteBuf.writeInt((int) (receiverReportBlock.getJitter() & 0xFFFFFFFFL));
             byteBuf.writeInt((int) (receiverReportBlock.getLsr() & 0xFFFFFFFFL));
             byteBuf.writeInt((int) (receiverReportBlock.getDlsr() & 0xFFFFFFFFL));
         }

     }

     private void parsePsFb(PsFbRtcpPacket psFbRtcpPacket, ByteBuf byteBuf) {
         byte one = (byte) ((psFbRtcpPacket.getVersion() & 0x03) << 6 | (psFbRtcpPacket.getPadding() & 0x01) << 5 | (psFbRtcpPacket.getFmt() & 0x1F));
         byteBuf.writeByte(one);
         byteBuf.writeByte(psFbRtcpPacket.getPayloadType());
         byteBuf.writeShort(psFbRtcpPacket.getLength());
         byteBuf.writeInt((int) (psFbRtcpPacket.getSenderSsrc() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (psFbRtcpPacket.getMediaSsrc() & 0xFFFFFFFFL));

         //丢包重传
         if (psFbRtcpPacket.getFirEntry() != null) {
             FirEntry firEntry = psFbRtcpPacket.getFirEntry();
             byteBuf.writeInt((int) (firEntry.getSsrc() & 0xFFFFFFFFL));
             byteBuf.writeByte(firEntry.getSeqNr());
             byteBuf.writeMedium(firEntry.getReserved());
             return;
         }

         //丢包重传
         ByteBuf fci = psFbRtcpPacket.getFci();
         if (fci != null && fci.isReadable()) {
             byteBuf.writeBytes(fci, fci.readerIndex(), fci.readableBytes());
         }
     }


     /**
      * 追加 SDES 报文，按实际写入长度回填公共头。
      * @param sdesRtcpPacket 包含 CNAME 的源描述
      * @param byteBuf 调用方持有的输出缓冲区，仅推进写索引，不接管引用
      * @throws IllegalArgumentException CNAME 超过 255 字节或描述块数量超出 5 位时抛出
      */
     private void parseSdes(SdesRtcpPacket sdesRtcpPacket, ByteBuf byteBuf) {
         int count = sdesRtcpPacket.getChunks().size();
         if (count > 0x1F) {
             log.warn("SDES 描述块数量超过 5 位范围，count={}", count);
             throw new IllegalArgumentException("SDES 描述块过多");
         }
         // RFC 3550 第 6.5 节：SC 占低 5 位，块内对齐不设置报文级 Padding 位。
         int start = byteBuf.writerIndex();
         byteBuf.writeByte((sdesRtcpPacket.getVersion() & 0x03) << 6 | count);
         byteBuf.writeByte(sdesRtcpPacket.getPayloadType());
         byteBuf.writeShort(0);
         for (SdesChunk chunk : sdesRtcpPacket.getChunks()) {
             int chunkStart = byteBuf.writerIndex();
             byteBuf.writeInt((int) (chunk.getSsrc() & 0xFFFFFFFFL));
             for (SdesItem item : chunk.getItems()) {
                 if (item instanceof CnameSdesItem cname) {
                     // 字段长度按 UTF-8 实际字节数计算。
                     byte[] bytes = cname.getCname().getBytes(StandardCharsets.UTF_8);
                     if (bytes.length > 0xFF) {
                         log.warn("SDES CNAME 超长，ssrc={}, bytes={}", chunk.getSsrc(), bytes.length);
                         throw new IllegalArgumentException("CNAME 超过 255 字节");
                     }
                     byteBuf.writeByte(item.getType().value);
                     byteBuf.writeByte(bytes.length);
                     byteBuf.writeBytes(bytes);
                 }
             }
             // 即使内容已经对齐也必须写 END，然后补齐到下一个 32 位边界。
             byteBuf.writeByte(SdesItemType.END.value);
             int used = byteBuf.writerIndex() - chunkStart;
             byteBuf.writeZero((Integer.BYTES - used % Integer.BYTES) % Integer.BYTES);
         }
         // 复合 RTCP 中仅计算当前子包，扣除公共头的第一个字。
         byteBuf.setShort(start + 2, (byteBuf.writerIndex() - start) / Integer.BYTES - 1);
     }

     private void parseSenderReport(SenderReportRtcpPacket senderReportRtcpPacket, ByteBuf byteBuf) {
         byte one = (byte) ((senderReportRtcpPacket.getVersion() & 0x03) << 6 | (senderReportRtcpPacket.getPadding() & 0x01) << 5 | (senderReportRtcpPacket.getRc() & 0x1F));
         byteBuf.writeByte(one);
         byteBuf.writeByte(senderReportRtcpPacket.getPayloadType());
         byteBuf.writeShort(senderReportRtcpPacket.getLength());
         byteBuf.writeInt((int) (senderReportRtcpPacket.getSsrc() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (senderReportRtcpPacket.getNtpSec() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (senderReportRtcpPacket.getNtpFrac() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (senderReportRtcpPacket.getRtpTimestamp() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (senderReportRtcpPacket.getSenderPacketCount() & 0xFFFFFFFFL));
         byteBuf.writeInt((int) (senderReportRtcpPacket.getSenderOctetCount() & 0xFFFFFFFFL));
     }
 }
