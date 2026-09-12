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


 import cn.duxinglan.media.impl.data.ExtensionData;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.media.impl.webrtc.stats.SenderReportInfo;

 import java.util.List;

 /**
  * MediaSink 接口定义了一个用于接收和处理媒体数据的抽象。
  * 它通常被用于实时通信场景中，通过该接口消费者可以处理 RTP 数据包并管理媒体流的控制。
  */
 public interface MediaSink {

     /**
      * 处理接收到的 RTP 数据包。
      * 该方法用于处理实时传输协议 (RTP) 数据流所传输的媒体数据，通常被用作后台媒体处理的主要入口点。
      *
      * @param packet 表示接收到的 RTP 数据包。包含了媒体数据和必要的协议信息，
      *               例如序列号、时间戳、同步源标识符(SSRC)等。
      */
     void onRtpPacket(RtpPacket packet, List<ExtensionData> extensionData);

     /**
      * 添加一个 {@code MediaStreamControl} 实例以管理媒体流的控制逻辑。
      * 通过此方法，可以将指定的 {@code MediaStreamControl} 与 {@code MediaSink} 关联，
      * 为媒体流提供附加的控制功能，例如发送 PLI 请求。
      *
      * @param mediaStreamControl 用于管理媒体流控制的 {@code MediaStreamControl} 实例。
      *                           该参数不能为 {@code null}，并应实现所需的控制逻辑。
      */
     void addMediaStreamControl(MediaStreamControl mediaStreamControl);

     /**
      * 接收源会话发布的不可变时钟快照，实现方负责投递到自身会话。
      * @param snapshot 最新的源时钟映射
      */
     default void onSenderClockSnapshot(SenderReportInfo.SenderClockSnapshot snapshot) {
     }

     /** 停止接收数据并安排所属会话中的资源清理。 */
     default void close() {
     }

     /** @return 接收端是否已拒绝新媒体 */
     default boolean isClosed() { return false; }
 }
