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
 package cn.duxinglan.media.impl.protocol.rtp.extension;


 import cn.duxinglan.media.impl.protocol.rtp.ExtensionElement;
 import cn.duxinglan.media.impl.protocol.rtp.RtpExtension;

 import java.util.List;
 import java.util.Optional;

 /**
  * 表示一个接口，用于选择适合的 RTP 扩展配置文件。
  * <p>
  * RTP（实时传输协议）扩展配置文件通常定义了一组功能属性，
  * 用于实现媒体流的定制化。这些扩展配置可以根据具体需求
  * 在不同场景中被选择或配置。
  * <p>
  * 实现此接口的类需提供具体的逻辑，以确定如何在多个可用配置文件中
  * 做出选择。
  */
 public interface RtpExtensionProfileSelector {


     Optional<RtpExtension> select(List<ExtensionElement> mappedElements);
 }
