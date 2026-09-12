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
 import cn.duxinglan.media.core.transport.MediaPacketSender;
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

     /**
      * 将媒体发送器的绑定异步提交到当前会话执行器。
      * 绑定执行后替换此前的发送器引用，不关闭原发送器。
      *
      * @param sender 已完成初始化的媒体发送器
      * @return 是否成功提交绑定任务，不代表绑定已完成
      */
     boolean bindMediaPacketSender(MediaPacketSender sender);

     /**
      * 将任务异步提交到当前会话的固定执行器。
      * 任务自身负责清理资源，提交失败时资源仍由调用方持有。
      *
      * @param taskName 用于日志定位的任务名称
      * @param task 待执行的非阻塞任务
      * @return 是否成功提交，不代表任务执行成功
      */
     boolean executeMediaTask(String taskName, Runnable task);

     /**
      * 投递持有资源的媒体任务；成功接管后无论执行、异常或关闭丢弃均调用 cleanup。
      * 拒绝时不调用 cleanup，资源仍由提交方释放。
      * @param taskName 任务名称
      * @param task 媒体处理逻辑
      * @param cleanup 成功接管后的资源释放逻辑
      * @return 是否接管任务和资源
      */
     boolean executePacketTask(String taskName, Runnable task, Runnable cleanup);

     /** @return 当前调用是否位于所属媒体执行器 */
     boolean inMediaThread();

     /** @return 会话是否已停止接受新任务 */
     boolean isClosed();

     /**
      * 投递生命周期清理任务，不受媒体及控制队列额度限制。
      * @param taskName 清理名称
      * @param task 不持有外部锁、不阻塞的清理逻辑
      * @return 是否接纳；会话已经关闭时由会话总清理负责回收
      */
     boolean executeCleanupTask(String taskName, Runnable task);

 }
