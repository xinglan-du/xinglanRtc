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
 package cn.duxinglan.media.core;

 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.core.stream.Router;
 import cn.duxinglan.media.impl.protocol.ChannelInRtpPacket;
 import cn.duxinglan.media.impl.protocol.rtcp.RtcpPacket;

 import java.util.List;

 /**
  * MediaSession 接口用于定义媒体会话的基本操作。
  * 媒体会话是一个抽象的媒体处理单元，负责管理 RTP 和 RTCP 数据包，
  * 维护会话的路由关系，以及通道上下文的添加与移除。
  * 该接口定义了与会话相关的核心方法，便于实现与媒体流的处理与管理。
  */
 public interface MediaSession {


     String getSessionId();

     void onRtpPacket(ChannelInRtpPacket rtpPacket);

     void addRouter(Router router);

     void addChannelContext(ChannelContext channelContext);

     void removeChannelContext(ChannelContext channelContext);

     void onRtcpPacket(List<RtcpPacket> rtcpPackets);

     void release();
 }
