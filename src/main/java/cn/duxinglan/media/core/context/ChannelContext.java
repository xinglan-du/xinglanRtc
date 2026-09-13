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
 package cn.duxinglan.media.core.context;


 import cn.duxinglan.media.transport.udp.BasePacket;
 import io.netty.buffer.ByteBuf;

 import java.net.InetSocketAddress;

 /**
  * ChannelContext 接口表示一个通道上下文，通过该接口可以获取远程地址、
  * 发送数据包以及分配网络通信缓冲区。
  * 它被设计为与网络通信相关组件交互的桥梁，提供了基本的通道管理功能。
  * <p>
  * 核心功能包括：
  * - 获取远程地址：提供与此通道相关联的远端网络地址信息。
  * - 数据发送：支持通过该通道发送 BasePacket 类型的数据包。
  * - 缓冲区分配：允许动态分配用于存储或传输数据的 ByteBuf 实例。
  */
 public interface ChannelContext {

     /**
      * 获取与当前通道关联的远程地址。
      * 该方法返回一个包含 IP 和端口的 InetSocketAddress 实例，
      * 用于标识远程端点的网络地址。
      *
      * @return 表示远程地址的 InetSocketAddress 实例。
      * 如果通道未关联任何远程地址，可能返回 null。
      */
     InetSocketAddress getRemoteAddress();

     /**
      * 通过通道上下文发送一个数据包。
      * 该方法用于将指定的 BasePacket 实例发送到与当前通道关联的目标网络地址。
      *
      * @param packet 要发送的 BasePacket 实例，表示需要通过网络传输的数据包。
      *               数据包的具体实现需要符合 BasePacket 接口规范。
      */
     void send(BasePacket packet);

     /**
      * 提交已编码的数据报，不修改输入缓冲区的索引。
      * 返回 true 时接管调用方的一次引用，之后负责释放。
      * 返回 false 时不接管引用，调用方必须自行释放。
      *
      * @param content 已完成编码及必要加密的数据报
      * @return 是否成功移交给发送队列，不代表网络发送成功
      */
     boolean sendEncoded(ByteBuf content);

     /**
      * 分配指定长度的 ByteBuf 实例。
      * 该方法用于分配用于网络通信的缓冲区，以便进行数据的发送或接收操作。
      *
      * @param length 要分配的缓冲区长度，单位为字节。必须为非负整数。
      * @return 分配的 ByteBuf 实例，可用于存储或传输数据。
      */
     ByteBuf allocateByteBuf(int length);

     /**
      * 分配一个默认容量的 {@code ByteBuf} 实例。
      * 该方法用于为网络通信动态提供缓冲区支持，特别是在数据包的解密、加密或其他处理过程中。
      *
      * @return 分配的 {@code ByteBuf} 实例，可用于存储、解密或加密数据。
      */
     ByteBuf allocateByteBuf();

     /**
      * 关闭当前通道或资源。
      * 调用此方法将释放相关资源并终止进一步的输入和输出操作。
      * 具体实现可能包括关闭网络连接、释放内存缓冲区或停止后台任务等操作。
      * <p>
      * 注意：
      * - 调用该方法后，通道可能不再可用。
      * - 如果有资源需要显式释放，确保调用此方法。
      */
     void close();
 }
