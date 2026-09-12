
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
  * 已完成编码及必要加密的 UDP 数据报。
  * 不自动 retain 缓冲区；成功移交发送队列后由队列负责 release。
  * 移交后提交方不得继续修改或释放该缓冲区。
  *
  * @param remoteAddress 目标地址
  * @param content       完整数据报，发送期间内容保持不变
  */
 public record EncodedDatagram(
         InetSocketAddress remoteAddress,
         ByteBuf content
 ) {
 }
