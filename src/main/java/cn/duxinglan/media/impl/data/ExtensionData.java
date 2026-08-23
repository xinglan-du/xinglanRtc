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
 package cn.duxinglan.media.impl.data;


 import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;

 /**
  * ExtensionData 是用于描述 RTP 扩展数据的不可变数据结构。
  * 它封装了扩展类型、长度以及实际扩展数据内容。
  * <p>
  * 此类通常用于处理通过 RTP 扩展头部传输的附加信息，
  * 例如时间偏移、音视频同步信息等。通过该类可以统一解析和访问 RTP 扩展数据。
  *
  * @param type   表示扩展数据的类型，用于标识扩展的定义和用途。
  * @param length 扩展数据的长度，以字节为单位，用于标识 data 字段的大小。
  * @param data   包含实际的扩展数据内容，通过字节数组存储。
  */
 public record ExtensionData(ExtensionType type, int length, byte[] data) {
 }
