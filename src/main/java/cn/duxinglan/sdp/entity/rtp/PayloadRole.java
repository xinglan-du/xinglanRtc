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

import lombok.extern.slf4j.Slf4j;

import java.util.List;

/** 根据 RTP 编码名称区分主媒体载荷、重传、冗余和前向纠错载荷。 */
@Slf4j
public enum PayloadRole {

    /** 重传载荷，编码名称为 rtx。 */
    RTX("rtx"),

    /** 冗余载荷，编码名称为 red。 */
    RED("red"),

    /** 前向纠错载荷，支持 ulpfec 和 flexfec 两种编码名称。 */
    FEC("ulpfec", "flexfec"),

    /** 主媒体载荷的默认角色，不配置编码名称，作为其他编码的分类结果。 */
    PRIMARY;

    /** 同一角色支持的编码名称；PRIMARY 对应空列表，仅用作默认分类。 */
    private final List<String> encodingNames;

    /**
     * 定义该角色支持的编码名称。
     * @param encodingNames 同一角色支持的编码名称，可为空
     */
    PayloadRole(String... encodingNames) {
        this.encodingNames = List.of(encodingNames);
    }

    /**
     * 根据编码名称查找载荷角色，保留未匹配辅助编码时作为主媒体载荷的分类规则。
     * @param encodingName SDP 中的 RTP 编码名称，忽略大小写
     * @return 对应辅助载荷角色，其他编码返回 PRIMARY
     * @throws IllegalArgumentException 编码名称为 null 时抛出
     */
    public static PayloadRole fromEncodingName(String encodingName) {
        if (encodingName == null) {
            log.warn("无法确定RTP载荷角色，编码名称为null");
            throw new IllegalArgumentException("RTP编码名称不能为null");
        }
        // 编码名称只在此处转换为角色，业务处理直接比较枚举项。
        for (PayloadRole payloadRole : values()) {
            for (String supportedEncodingName : payloadRole.encodingNames) {
                if (supportedEncodingName.equalsIgnoreCase(encodingName)) {
                    return payloadRole;
                }
            }
        }
        return PRIMARY;
    }
}
