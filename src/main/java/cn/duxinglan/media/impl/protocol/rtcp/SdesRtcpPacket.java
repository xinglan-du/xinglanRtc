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
package cn.duxinglan.media.impl.protocol.rtcp;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

/** 保存 RTCP 源描述块及其报文头。 */
@EqualsAndHashCode(callSuper = true)
@Data
public class SdesRtcpPacket extends RtcpPacket {


    private int sc;

    private List<SdesChunk> chunks = new ArrayList<>();

    public void addChunk(SdesChunk chunk) {
        chunks.add(chunk);
    }

    /**
     * 按 RFC 3550 第 6.5 节计算出站 SDES 长度字段。
     * @return 除公共头外所有描述块占用的 32 位字数
     */
    public int calculateLength() {
        int words = 0;
        for (SdesChunk chunk : chunks) {
            // 每块包含 32 位 SSRC 和必需的一个 END 字节，再逐项计入类型、长度及内容。
            int bytes = Integer.BYTES + 1;
            for (SdesItem item : chunk.getItems()) {
                if (item instanceof CnameSdesItem) {
                    bytes += 2 + item.getLength();
                }
            }
            // 每块独立补齐到 32 位边界。
            words += Math.ceilDiv(bytes, Integer.BYTES);
        }
        return words;
    }
}
