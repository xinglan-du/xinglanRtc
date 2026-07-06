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
 package cn.duxinglan.media.core.signaling;

 /**
  * SignalingConnection 抽象类定义了一个用于处理信令通信的基础结构。
  * 该类提供了发送初始化消息和端点消息的具体实现，但抽象了实际信令的发送行为，
  * 需要具体子类提供实现。
  * <p>
  * 该类的主要职责包括：
  * 1. 提供便捷的方法用于生成并发送特定类型的信令消息。
  * 2. 强制子类实现信令传输的具体逻辑。
  * <p>
  * 支持的信令类型包括：
  * - INIT_MESSAGE：初始化信令，表示初始连接或状态的消息。
  * - ENDPOINT_MESSAGE：端点信令，用于与特定目标进行数据通信的信令。
  * <p>
  * 方法概述：
  * - {@code sendInitMessage(Object data)}：构造并发送初始化信令。
  * - {@code sendEndpointMessage(String id, Object data)}：构造并发送指定目标的端点信令。
  * - {@code sendSignal(SignalMessage msg)}：抽象方法，供子类实现信令的具体发送过程。
  */
 public abstract class SignalingConnection {

     public void sendInitMessage(Object data) {
         sendSignal(new SignalMessage(SignalingType.INIT_MESSAGE, data));
     }

     public void sendEndpointMessage(String id, Object data) {
         sendSignal(new SignalMessage(SignalingType.ENDPOINT_MESSAGE,  new EndpointMessage(id, data)));
     }

     protected abstract void sendSignal(SignalMessage msg);
 }
