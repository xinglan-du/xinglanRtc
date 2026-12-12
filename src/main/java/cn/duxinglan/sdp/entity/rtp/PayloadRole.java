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
package cn.duxinglan.sdp.entity.rtp;

import cn.duxinglan.sdp.entity.type.CodecType;

/** 区分 RTP 主媒体、重传、冗余和前向纠错载荷，编码映射由 CodecType 维护。 */
public enum PayloadRole {

    /** 重传载荷。 */
    RTX,
    /** 冗余载荷。 */
    RED,
    /** 前向纠错载荷。 */
    FEC,
    /** 主媒体载荷，也是未登记编码的默认分类。 */
    PRIMARY;

    /**
     * 根据编码名称查找载荷角色，保留现有调用入口。
     * @param encodingName SDP 中的 RTP 编码名称，忽略大小写
     * @return 对应载荷角色，未登记编码返回 PRIMARY
     * @throws IllegalArgumentException 编码名称为 null 时抛出
     */
    public static PayloadRole fromEncodingName(String encodingName) {
        return CodecType.fromEncodingName(encodingName).getPayloadRole();
    }
}
