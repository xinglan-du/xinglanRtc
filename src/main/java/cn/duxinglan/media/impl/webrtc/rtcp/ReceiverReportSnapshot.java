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
package cn.duxinglan.media.impl.webrtc.rtcp;


 /**
  * 表示 RTCP 接收报告（Receiver Report）的快照。
  *
  * Receiver Report 是 RTCP 协议的一部分，用于统计和报告 RTP 会话中接收数据的质量指标。
  * 该类是不可变的记录类型，用于存储一个接收报告快照的核心统计信息。
  *
  * 属性说明:
  * - fractionLost: 丢包比例，表示接收的数据包中丢失的数据包占比（以 255 为单位，即 1 表示约 0.39%）。
  * - cumulativeLost: 累计丢失数据包的数量。
  * - extendedMaxSeq: 扩展的最大序列号，包含回绕周期的计算。
  * - jitter: 接收数据的抖动，用于衡量数据包之间到达时间的变化程度。
  * - lsr: 上一个 Sender Report 的时间戳值（32 位 NTP 中间位格式）。
  * - dlsr: 延迟自上一次 Sender Report 的时间间隔（以 1/65536 秒为单位）。
  */
 public record ReceiverReportSnapshot(int fractionLost, long cumulativeLost, long extendedMaxSeq, long jitter, long lsr,
                                      long dlsr) {

 }
