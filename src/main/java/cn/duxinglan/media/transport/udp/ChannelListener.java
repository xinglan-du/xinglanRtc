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
 package cn.duxinglan.media.transport.udp;


 import io.netty.buffer.ByteBuf;

 import java.net.InetSocketAddress;

 /**
  * ChannelListener 是一个接口，用于定义通道接收数据的监听器。
  * <p>
  * 实现该接口的类需要提供对接收到的数据包的处理能力。
  * 通常用于处理网络通信中的入站数据包。
  */
 public interface ChannelListener {


     /**
      * 同步接管原始入站引用，所有返回和异常路径必须负责释放；异步处理需保留独立引用。
      * @param socketAddress 远端地址
      * @param packet 调用方移交的一次引用
      */
     void onReceive(InetSocketAddress socketAddress, ByteBuf packet);
 }
