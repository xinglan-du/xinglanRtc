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
 package cn.duxinglan.sdp.entity.session;

 /**
  * 表示会话描述协议(SDP)中关于扩展映射是否允许混合的设置。
  * <p>
  * ExtMapAllowMixed 是 SDP 中一个特定的功能，用于确定在媒体协商过程中，
  * 是否支持混合多种扩展头部映射的能力。此记录类用于封装相关的布尔值信息。
  */
 public record ExtMapAllowMixed(boolean value) {


 }
