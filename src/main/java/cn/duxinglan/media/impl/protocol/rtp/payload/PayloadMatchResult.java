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

/** 编码参数的匹配结论，只有完全匹配或确认兼容时才能建立转发映射。 */
public enum PayloadMatchResult {
    /** 双方声明的编码参数一致。 */
    EXACT_MATCH,
    /** 声明不同，但按协议规则确认兼容。 */
    COMPATIBLE,
    /** 尚需核实实际媒体参数是否满足接收限制。 */
    CONDITIONAL,
    /** 双方编码格式不兼容。 */
    INCOMPATIBLE
}
