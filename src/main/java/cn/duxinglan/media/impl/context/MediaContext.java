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
 package cn.duxinglan.media.impl.context;


 public interface MediaContext {


     /**
      * 获取当前的入站媒体上下文。
      *
      * @return 入站媒体上下文的实例
      */
     InboundMediaContext getInboundMediaContext();

     /**
      * 获取当前的出站媒体上下文。
      *
      * @return 出站媒体上下文的实例，用于管理和查询与出站媒体流相关的配置信息及元数据。
      */
     OutboundMediaContext getOutboundMediaContext();
 }
