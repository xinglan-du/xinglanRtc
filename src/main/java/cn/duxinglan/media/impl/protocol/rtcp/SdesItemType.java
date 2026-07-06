package cn.duxinglan.media.impl.protocol.rtcp;

import lombok.extern.slf4j.Slf4j;

/**
 *
 * 版权所有 (c) 2025 www.duxinglan.cn
 * <p>
 * 项目名称：xinglanRtc
 * <p>
 * 本文件属于 xinglanRtc 项目的一部分。
 * <p>
 * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
 * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
 * 收费运维、收费技术支持等行为。
 * <p>
 * 详情请参阅项目根目录下的 LICENSE 文件。
 **/
@Slf4j
public enum SdesItemType {

    END(0x00),
    CNAME(0x01),


    ;


    public final int value;

    SdesItemType(int value) {
        this.value = value;
    }


    public static SdesItemType fromValue(int value) {
        for (SdesItemType type : SdesItemType.values()) {
            if (type.value == value) {
                return type;
            }
        }
        log.warn("未实现的SdesItemType:{}", value);
        return null;
    }
}
