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
package cn.duxinglan.media.impl.protocol.rtp;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证 RFC 8285 RTP Header Extension 元素解析行为。
 */
class RtpExtensionTest {

    /**
     * 验证 one-byte 格式会跳过 padding、解析长度并在保留 ID 处停止。
     */
    @Test
    void shouldParseAndConsumeOneByteExtension() {
        ByteBuf data = Unpooled.wrappedBuffer(new byte[]{0x00, 0x12, 0x11, 0x22, 0x33, 0x20, 0x44, (byte) 0xF0});
        try {
            RtpExtension extension = new RtpExtension(0xBEDE, data);

            List<ExtensionElement> elements = extension.getExtensionElements();
            assertEquals(0, data.readableBytes());
            assertEquals(2, elements.size());
            assertElement(elements.get(0), 1, new byte[]{0x11, 0x22, 0x33});
            assertElement(elements.get(1), 2, new byte[]{0x44});
        } finally {
            data.release();
        }
    }

    /**
     * 验证 two-byte 格式支持 appbits、padding 和零长度元素。
     */
    @Test
    void shouldParseTwoByteExtensionWithAppBitsAndPadding() {
        ByteBuf data = Unpooled.directBuffer();
        try {
            data.writeBytes(new byte[]{0x00, 0x01, 0x02, 0x55, 0x66, 0x02, 0x00, 0x00});
            RtpExtension extension = new RtpExtension(0x100A, data);

            List<ExtensionElement> elements = extension.getExtensionElements();
            assertEquals(0, data.readableBytes());
            assertEquals(2, elements.size());
            assertElement(elements.get(0), 1, new byte[]{0x55, 0x66});
            assertElement(elements.get(1), 2, new byte[0]);
        } finally {
            data.release();
        }
    }

    /**
     * 验证声明长度超过剩余数据时停止解析该元素。
     */
    @Test
    void shouldStopAtTruncatedExtensionElement() {
        ByteBuf data = Unpooled.wrappedBuffer(new byte[]{0x10, 0x01, 0x23, 0x02});
        try {
            RtpExtension extension = new RtpExtension(0xBEDE,  data);

            List<ExtensionElement> elements = extension.getExtensionElements();
            assertEquals(1, elements.size());
            assertElement(elements.getFirst(), 1, new byte[]{0x01});
        } finally {
            data.release();
        }
    }

    /**
     * 断言扩展元素的标识、长度和内容。
     *
     * @param element 待验证的扩展元素
     * @param id      预期元素标识
     * @param data    预期元素数据
     */
    private void assertElement(ExtensionElement element, int id, byte[] data) {
        assertEquals(id, element.getId());
        assertEquals(data.length, element.getLength());
        assertArrayEquals(data, element.getData());
    }
}
