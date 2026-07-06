/*
 * 版权所有 (c) 2025 www.duxinglan.cn
 * <p>
 * 项目名称：xinglanRtc
 * <p>
 * 本文件属于 xinglanRtc 项目的一部分。
 * <p>
 * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
 * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
 * 收费运维、收费技术支持等行为。
 * <p>
 * 详情请参阅项目根目录下的 LICENSE 文件。
 */
package cn.duxinglan.media.impl.dtls;

import cn.duxinglan.media.transport.udp.BasePacket;
import io.netty.buffer.ByteBuf;

/**
 * DtlsOutputPacket 是一个用于封装 DTLS 输出数据包的类。
 * 它实现了 BasePacket 接口，并提供了基本的数据包写出功能。
 * <p>
 * 该类将 DTLS 输出的字节数组与其偏移量和长度封装到一个对象中，
 * 便于后续数据传输时的操作。
 * <p>
 * 构造方法：
 * - 通过构造函数接收字节数组、偏移量和长度，并初始化对应的字段。
 * <p>
 * 方法说明：
 * 1. getTotalLength():
 * - 返回数据包的总长度（len）。
 * <p>
 * 2. writeTo(ByteBuf out):
 * - 将封装的字节数据写入到指定的 ByteBuf 缓冲区。
 */
public class DtlsOutputPacket implements BasePacket {

    private final byte[] buf;
    private final int off;
    private final int len;

    public DtlsOutputPacket(byte[] buf, int off, int len) {
        this.buf = buf;
        this.off = off;
        this.len = len;
    }

    public int getTotalLength() {
        return len;
    }

    public void writeTo(ByteBuf out) {
        out.writeBytes(buf, off, len);
    }


}
