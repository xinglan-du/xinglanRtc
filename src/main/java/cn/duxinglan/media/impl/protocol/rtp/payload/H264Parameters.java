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

import java.util.Map;

/**
 * H264 编码参数快照，使用规范化的子配置和级别进行匹配。
 * @param profile 编码子配置
 * @param level 默认编码级别
 * @param packetizationMode RTP 分包模式
 * @param levelAsymmetryAllowed 当前端是否允许双向级别不同
 * @param additional 其他尚未解释的格式参数
 */
@Slf4j
public record H264Parameters(Profile profile, Level level, PacketizationMode packetizationMode,
                             boolean levelAsymmetryAllowed, Map<String, String> additional) implements CodecParameters {

    /**
     * 固化未解释的约束，避免跨会话共享可变 SDP 属性。
     * @param profile 编码子配置
     * @param level 编码级别
     * @param packetizationMode 分包模式
     * @param levelAsymmetryAllowed 是否允许级别不对称
     * @param additional 附加格式参数
     * @throws IllegalArgumentException 必填参数缺失时抛出
     */
    public H264Parameters {
        if (profile == null || level == null || packetizationMode == null || additional == null) {
            log.error("H264 参数不完整，profile={}, level={}, mode={}", profile, level, packetizationMode);
            throw new IllegalArgumentException("H264 参数不完整");
        }
        // 只共享只读快照，防止原 SDP 修改后影响已确认格式。
        additional = Map.copyOf(additional);
    }

    /** RFC 6184 第 8.1 节定义的分包模式。 */
    public enum PacketizationMode {
        /** 单 NAL 单元。 */
        SINGLE_NAL("0"),
        /** 非交错分包。 */
        NON_INTERLEAVED("1"),
        /** 交错分包。 */
        INTERLEAVED("2");

        /** SDP packetization-mode 编码。 */
        final String code;

        /**
         * 关联分包模式编码。
         * @param code SDP 参数值
         */
        PacketizationMode(String code) {
            this.code = code;
        }
    }

    /** 支持的 H264 子配置，使用规范化的 profile_idc 和 profile-iop 输出。 */
    public enum Profile {
        /** 基线。 */
        BASELINE(0x4200),
        /** 受限基线。 */
        CONSTRAINED_BASELINE(0x42e0),
        /** 主配置。 */
        MAIN(0x4d00),
        /** 高配置。 */
        HIGH(0x6400),
        /** 受限高配置。 */
        CONSTRAINED_HIGH(0x640c),
        /** 高 4:4:4 预测配置（High 4:4:4 Predictive）。 */
        HIGH_444_PREDICTIVE(0xf400);

        /** profile-level-id 的高 16 位，无符号。 */
        final int code;

        /**
         * 绑定规范化的配置编码。
         * @param code 前两个字节的组合值
         */
        Profile(int code) {
            this.code = code;
        }

        /**
         * 判断 Level 1b 的信令方式。
         * @return 是否使用 constraint_set3_flag 区分 1b 与 1.1
         */
        boolean usesConstraintFlag() {
            return this == BASELINE || this == CONSTRAINED_BASELINE || this == MAIN;
        }
    }

    /** H264 级别按解码能力从低到高排列，协议编码独立于枚举顺序。 */
    public enum Level {
        /** 级别 1。 */
        LEVEL_1(10),
        /** 级别 1b。 */
        LEVEL_1B(9),
        /** 级别 1.1。 */
        LEVEL_1_1(11),
        /** 级别 1.2。 */
        LEVEL_1_2(12),
        /** 级别 1.3。 */
        LEVEL_1_3(13),
        /** 级别 2。 */
        LEVEL_2(20),
        /** 级别 2.1。 */
        LEVEL_2_1(21),
        /** 级别 2.2。 */
        LEVEL_2_2(22),
        /** 级别 3。 */
        LEVEL_3(30),
        /** 级别 3.1。 */
        LEVEL_3_1(31),
        /** 级别 3.2。 */
        LEVEL_3_2(32),
        /** 级别 4。 */
        LEVEL_4(40),
        /** 级别 4.1。 */
        LEVEL_4_1(41),
        /** 级别 4.2。 */
        LEVEL_4_2(42),
        /** 级别 5。 */
        LEVEL_5(50),
        /** 级别 5.1。 */
        LEVEL_5_1(51),
        /** 级别 5.2。 */
        LEVEL_5_2(52),
        /** 级别 6。 */
        LEVEL_6(60),
        /** 级别 6.1。 */
        LEVEL_6_1(61),
        /** 级别 6.2。 */
        LEVEL_6_2(62);

        /** 无符号 8 位 level_idc，基线和主配置的 1b 在序列化时另行转换。 */
        final int code;

        /**
         * 绑定级别编码。
         * @param code level_idc 的值
         */
        Level(int code) {
            this.code = code;
        }
    }
}
