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
package cn.duxinglan.media.impl.protocol.rtp.payload;

import io.netty.buffer.ByteBuf;
import java.util.Optional;

/** 校验 RFC 2198 冗余块边界，并在订阅者独占副本中改写各块 PT。 */
public final class RedPayloadRewriter {

    /** F 位为 1 表示后面还有一个块头。 */
    private static final int FOLLOW = 0x80;
    /** 低 7 位为块 PT。 */
    private static final int PT_MASK = 0x7f;
    /** 冗余块头长度，单位字节。 */
    private static final int HEADER_BYTES = 4;
    /** 冗余块头低 10 位为冗余数据字节数。 */
    private static final int LENGTH_MASK = 0x3ff;

    /** 不持有会话状态。 */
    private RedPayloadRewriter() {
    }

    /**
     * 校验并重写 RED 载荷，不修改输入内容、索引或引用计数。
     * @param source RTP 头之后的载荷，包含可能存在的尾部填充
     * @param padded RTP 是否声明填充
     * @param format 当前上行 RED 的有效层声明
     * @param mapping 当前订阅映射
     * @return 成功返回由调用方释放一次的独立副本，非法或无映射时为空
     */
    public static Optional<ByteBuf> rewrite(ByteBuf source, boolean padded, RedParameters format,
                                             RtpPayloadMapping mapping) {
        int start = source.readerIndex();
        int end = source.writerIndex();
        if (start == end) {
            return Optional.empty();
        }
        // RFC 3550 第 5.1 节：尾字节包含填充自身的长度，填充不能算作主块数据。
        if (padded) {
            int padding = source.getUnsignedByte(end - 1);
            if (padding == 0 || padding >= end - start) {
                return Optional.empty();
            }
            end -= padding;
        }
        int offset = start;
        int layers = 0;
        // RFC 2198 第 3 节：先连续存放全部头，再依次存放冗余数据和主数据。
        while (offset < end && (source.getUnsignedByte(offset) & FOLLOW) != 0) {
            if (end - offset < HEADER_BYTES || ++layers >= format.payloadTypes().size()) {
                return Optional.empty();
            }
            int blockLength = source.getUnsignedShort(offset + 2) & LENGTH_MASK;
            end -= blockLength;
            offset += HEADER_BYTES;
        }
        if (end - offset <= 1) {
            return Optional.empty();
        }
        // SDP 从主层开始，线上按最旧冗余层到主层排列。起流时允许少发冗余层。
        ByteBuf copy = source.copy();
        boolean transferred = false;
        try {
            for (int layer = 0; layer <= layers; layer++) {
                int index = offset - layer * HEADER_BYTES;
                int header = source.getUnsignedByte(index);
                int pt = header & PT_MASK;
                int target = mapping.targetPayloadType(pt);
                if (pt != format.payloadTypes().get(layer) || target == RtpPayloadMapping.UNMAPPED) {
                    return Optional.empty();
                }
                // 只替换低 7 位，不改动 F 位、时间偏移、块长与编码数据。
                copy.setByte(copy.readerIndex() + (index - start), (header & FOLLOW) | target);
            }
            transferred = true;
            return Optional.of(copy);
        } finally {
            if (!transferred) {
                copy.release();
            }
        }
    }
}
