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
 package cn.duxinglan.media.core.producer;


 import cn.duxinglan.media.core.stream.MediaStream;
 import cn.duxinglan.media.core.stream.MediaStreamControl;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpPacket;
 import cn.duxinglan.media.transport.udp.BasePacket;

 public interface Producer extends MediaStream, MediaStreamControl {

     //获取当前流要处理的所有ssrc
     long[] getSsrc();

     /**
      * 处理接收到的 RTP 数据包。
      * 此方法用于在传入的 RTP 数据包到达时进行处理。
      *
      * @param rtpPacket 表示接收到的 RTP 数据包的容器对象。
      *                  其中包含了原始入站包 {@code inboundPacket} 和 RTP 包 {@code rtpPacket}。
      */
     void onRtpPacket(ChannelInRtpPacket rtpPacket);

     /**
      * 处理接收到的 RTCP 数据包。
      * 此方法在收到 RTCP 数据包后调用，用于处理该数据包，例如解析内容或分发到相应的处理逻辑。
      *
      * @param rtcpPacket 表示接收到的 RTCP 数据包的对象。
      *                   该对象包含了与 RTCP 协议相关的字段，例如版本号、长度、填充位和载荷类型。
      */
     void onRtcpPacket(RtcpPacket rtcpPacket);

     RtcpPacket generatedRtcp();


     /**
      * 定义一个生产者事件处理的接口，用于处理生产者侧的事件回调。
      * <p>
      * 此接口的目的是支持生产者在收到特定事件（例如 RTCP 包）时触发相应的处理逻辑。
      * 该接口通常在媒体流的生产者实现中被使用，作为事件处理的一部分。
      */
     public interface ProducerEvent {

         /**
          * 当接收到 RTCP 包时触发的回调方法。
          * <p>
          * 该方法用于处理与 RTCP（实时传输控制协议）包相关的事件，
          * 通常由生产者在接收到 RTCP 包时调用，以便采取相应的逻辑操作。
          *
          * @param packet 表示接收到的 RTCP 包，封装了 RTCP 数据的基础抽象。
          */
         void onRtcpPacket(BasePacket packet);
     }
 }
