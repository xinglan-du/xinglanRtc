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

 /**
  * MediaStream 接口定义了媒体流的基本操作，用于添加和移除媒体数据的接收端。
  * <p>
  * 实现该接口的类通常负责管理媒体流的生命周期，并支持将媒体数据分发给多个接收者。
  * 通过此接口，可以动态地添加或移除 {@code MediaSink} 实例，从而实现媒体流的订阅与取消订阅。
  */
 public interface MediaStream {

     void addSink(MediaSink sink);

     void removeSink(MediaSink sink);

     /**
      * 异步挂载接收端，不阻塞等待目标会话。
      * @param sink 目标接收端
      * @return 是否完成挂载
      */
     default java.util.concurrent.CompletionStage<Boolean> addSinkAsync(MediaSink sink) {
         addSink(sink);
         return java.util.concurrent.CompletableFuture.completedFuture(true);
     }
 }
