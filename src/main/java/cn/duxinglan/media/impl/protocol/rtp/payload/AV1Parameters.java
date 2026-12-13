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
 * AV1 RTP 格式声明，参数含义由协商方向决定。
 * @param profile 编码配置
 * @param levelIndex 5 位无符号级别索引，支持 0 至 23 及特殊值 31
 * @param tier 码率等级
 */
@Slf4j
public record AV1Parameters(Profile profile, int levelIndex, Tier tier) implements CodecParameters {

    /** AV1 RTP 第 7.2 节规定的缺省配置，Level 3.1 对应索引 5。 */
    public static final AV1Parameters DEFAULT = new AV1Parameters(Profile.MAIN, 5, Tier.MAIN);

    /**
     * 校验配置与级别索引。
     * @param profile 编码配置
     * @param levelIndex 级别索引
     * @param tier 码率等级
     * @throws IllegalArgumentException 配置缺失或级别索引无效时抛出
     */
    public AV1Parameters {
        // AV1 附录 A 保留索引 24 至 30，31 表示无特定级别限制。
        if (profile == null || tier == null || levelIndex < 0 || (levelIndex > 23 && levelIndex != 31)) {
            log.warn("AV1 参数无效，profile={}, level-idx={}, tier={}", profile, levelIndex, tier);
            throw new IllegalArgumentException("AV1 编码参数无效");
        }
    }

    /** AV1 编码配置。 */
    public enum Profile {
        /** 主编码配置。 */
        MAIN(0),
        /** 高编码配置。 */
        HIGH(1),
        /** 专业编码配置。 */
        PROFESSIONAL(2);

        /** SDP 中的编码配置编号。 */
        final int code;

        /**
         * 绑定协议编码。
         * @param code 编码配置编号
         */
        Profile(int code) {
            this.code = code;
        }
    }

    /** AV1 码率等级。 */
    public enum Tier {
        /** 主码率等级。 */
        MAIN(0),
        /** 高码率等级。 */
        HIGH(1);

        /** SDP 中的码率等级编号。 */
        final int code;

        /**
         * 绑定协议编码。
         * @param code 码率等级编号
         */
        Tier(int code) {
            this.code = code;
        }
    }
}
