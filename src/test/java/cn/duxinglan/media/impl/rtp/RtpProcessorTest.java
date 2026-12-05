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

import cn.duxinglan.media.impl.protocol.rtp.ExtensionElementType;
import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;
import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证 RTP 报文解析过程中的 Header Extension 边界和负载起点。
 */
class RtpProcessorTest {

    /**
     * 验证扩展头、扩展数据和媒体负载可以被准确分离。
     */
    @Test
    void shouldParseHeaderExtensionAndPayloadSeparately() {
        ByteBuf packet = Unpooled.buffer();
        try {
            packet.writeByte(0x90);
            packet.writeByte(96);
            packet.writeShort(1);
            packet.writeInt(2);
            packet.writeInt(3);
            packet.writeShort(0xBEDE);
            packet.writeShort(1);
            packet.writeBytes(new byte[]{0x10, 0x01, 0x00, 0x00});
            packet.writeBytes(new byte[]{0x55, 0x66});

            RtpPacket rtpPacket = new RtpProcessor(null).parseBytebufToRtpPacket(packet);

            assertNotNull(rtpPacket);
            assertEquals(0, packet.readerIndex());
            RtpExtension extension = rtpPacket.getRtpExtension();
            assertEquals(ExtensionElementType.ONE_BYTE, extension.getProfileType());
            assertEquals(1, extension.getLengthInWords());
            assertArrayEquals(new byte[]{0x55, 0x66}, readBytes(rtpPacket.getPayload()));
        } finally {
            packet.release();
        }
    }

    /**
     * 验证扩展声明长度超过剩余数据时返回安全失败结果。
     */
    @Test
    void shouldRejectTruncatedHeaderExtension() {
        ByteBuf packet = Unpooled.buffer();
        try {
            packet.writeByte(0x90);
            packet.writeByte(96);
            packet.writeShort(1);
            packet.writeInt(2);
            packet.writeInt(3);
            packet.writeShort(0xBEDE);
            packet.writeShort(2);
            packet.writeInt(0x10010000);

            RtpPacket rtpPacket = new RtpProcessor(null).parseBytebufToRtpPacket(packet);

            assertNull(rtpPacket);
            assertEquals(0, packet.readerIndex());
        } finally {
            packet.release();
        }
    }

    /**
     * 将缓冲区可读内容复制为字节数组且不修改其读索引。
     *
     * @param byteBuf 待读取的缓冲区
     * @return 缓冲区可读内容的副本
     */
    private byte[] readBytes(ByteBuf byteBuf) {
        byte[] data = new byte[byteBuf.readableBytes()];
        byteBuf.getBytes(byteBuf.readerIndex(), data);
        return data;
    }
}
