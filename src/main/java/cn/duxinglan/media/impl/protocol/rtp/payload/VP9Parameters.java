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
package cn.duxinglan.media.impl.protocol.rtp.payload;

import lombok.extern.slf4j.Slf4j;

/**
 * 保存 VP9 有效配置及其声明方式，用于区分显式匹配和缺省兼容。
 * @param profile 已应用缺省值的 VP9 配置
 * @param profileExplicit 是否显式声明了 profile-id
 */
@Slf4j
public record VP9Parameters(Profile profile, boolean profileExplicit) implements CodecParameters {

    /**
     * 保证未声明的配置符合 RFC 9628 第 6 节的缺省规则。
     * @param profile 有效配置
     * @param profileExplicit 是否显式声明配置
     * @throws IllegalArgumentException 配置为空或隐式配置不是 Profile 0 时抛出
     */
    public VP9Parameters {
        if (profile == null || (!profileExplicit && profile != Profile.PROFILE_0)) {
            log.warn("VP9配置与声明方式不一致，profile={}, explicit={}", profile, profileExplicit);
            throw new IllegalArgumentException("VP9配置无效");
        }
    }

    /** VP9 编码配置及其 SDP profile-id 编码。 */
    public enum Profile {
        /** 8 位 4:2:0。 */
        PROFILE_0("0"),
        /** 8 位非 4:2:0 配置。 */
        PROFILE_1("1"),
        /** 10 或 12 位 4:2:0。 */
        PROFILE_2("2"),
        /** 10 或 12 位非 4:2:0 配置。 */
        PROFILE_3("3");

        /** SDP 中使用的十进制配置编号，取值为 0 至 3。 */
        private final String code;

        /**
         * 绑定协议编号。
         * @param code SDP 配置编号
         */
        Profile(String code) {
            this.code = code;
        }

        /**
         * 获取稳定的 SDP 协议编码。
         * @return profile-id 的十进制文本
         */
        String code() {
            return code;
        }

        /**
         * 解析显式声明的配置编号。
         * @param code SDP 中的 profile-id
         * @return 对应的 VP9 配置
         * @throws IllegalArgumentException 配置编号不受支持时抛出
         */
        static Profile fromCode(String code) {
            for (Profile profile : values()) {
                if (profile.code.equals(code)) {
                    return profile;
                }
            }
            // 非法声明不能按缺省配置接受，避免错误建立转发映射。
            log.warn("VP9 profile-id 无效，要求为 0 至 3 的单个数字");
            throw new IllegalArgumentException("VP9 profile-id 无效");
        }
    }
}
