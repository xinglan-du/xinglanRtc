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
 package cn.duxinglan.media.core.consumer;


 import cn.duxinglan.media.core.stream.MediaSink;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpPacket;
 import cn.duxinglan.media.transport.udp.BasePacket;
 import org.jspecify.annotations.Nullable;

 /**
  * 表示一个消费者接口，该接口继承自 {@code MediaSink}，用于处理媒体数据的接收和消费。
  * 主要用于处理实时通信场景中的 RTP 和 RTCP 数据包。
  */
 public interface Consumer extends MediaSink {

     /**
      * 处理接收到的 RTCP 数据包。
      *
      * @param rtcpPacket 要处理的 RTCP 数据包对象，包含与实时传输控制协议相关的信息。
      *                   该对象封装了 RTCP 数据包的版本信息、填充字段、载荷类型和长度等属性，
      *                   用于支持实时音视频的统计与控制。
      */
     void onRtcpPacket(RtcpPacket rtcpPacket);

     @Nullable RtcpPacket[] generatedRtcp();

     /**
      * ConsumerEvent 接口定义了消费者事件的回调方法，用于处理接收到的 RTP 数据包。
      * 该接口通常用于实时音视频通信场景中，作为一种机制让实现者可以对接收到的
      * 媒体数据进行自定义处理或分析。
      */
     public interface ConsumerEvent {

         /**
          * 当接收到消费者的 RTP 数据包时触发的回调方法。
          * 用于处理接收到的媒体数据，实现者可以根据需求对数据包进行解析和处理。
          *
          * @param packet 表示接收到的 RTP 数据包，包含与媒体数据相关的信息。
          */
         void onConsumerRtpPacket(BasePacket packet);
     }
 }
