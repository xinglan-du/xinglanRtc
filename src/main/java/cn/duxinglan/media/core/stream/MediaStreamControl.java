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
 package cn.duxinglan.media.core.stream;

 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;

 import java.util.Optional;

 /**
  * MediaStreamControl 接口定义了媒体流的控制逻辑。
  * <p>
  * 此接口通常用于管理与媒体流相关的控制行为，例如发送 PLI（Picture Loss Indication）。
  * 媒体处理组件可以通过实现该接口来执行媒体流控制操作，以维持或优化媒体流的质量。
  */
 public interface MediaStreamControl {

     /**
      * 处理 Picture Loss Indication (PLI) 请求的回调方法。
      * <p>
      * 当接收到 RTCP PLI 包时，触发该方法以指示需要重新发送
      * 关键帧（I帧）。该方法通常由媒体流控制逻辑实现，用于优化实时
      * 媒体流的可用性。
      * <p>
      * 典型用例包括在 WebRTC 或其他实时媒体流传输协议中，
      * 当接收方检测到丢失了必要的关键帧时，发送 PLI 请求以确保
      * 媒体流的连续性和质量。
      */
     void onPLI();

     /**
      * 获取最新的发送方时钟快照。
      * <p>
      * 该方法返回一个封装了发送方报告的时钟数据的 {@code Optional} 实例，
      * 如果当前没有可用的时钟快照，则返回 {@code Optional.empty()}。
      * 发送方时钟快照通常包含 NTP 时间戳、RTP 时间戳、到达时间等信息，
      * 可用于后续的同步或统计分析。
      *
      * @return 一个封装了最新的发送方时钟快照的 {@code Optional} 实例；
      * 如果没有可用的时钟快照，则返回 {@code Optional.empty()}。
      */
     Optional<SenderReportInfo.SenderClockSnapshot> getLatestSenderClockSnapshot();
 }
