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

import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.Level;
import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.PacketizationMode;
import cn.duxinglan.media.impl.protocol.rtp.payload.H264Parameters.Profile;
import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** 按 RFC 6184 第 8 节处理 H264 SDP 参数及不转码场景下的兼容性。 */
@Slf4j
public final class H264CodecHandler implements CodecHandler<H264Parameters> {

    /** 编码子配置、约束位及级别的三个字节。 */
    private static final String PROFILE = "profile-level-id";
    /** RTP 分包模式。 */
    private static final String MODE = "packetization-mode";
    /** 双向使用不同级别的许可。 */
    private static final String ASYMMETRY = "level-asymmetry-allowed";
    /** profile-iop 中的 constraint_set3_flag。 */
    private static final int CONSTRAINT_SET_3 = 0x10;

    /** @return H264 参数的运行时类型 */
    @Override
    public Class<H264Parameters> parameterType() {
        return H264Parameters.class;
    }

    /**
     * 读取 RFC 6184 第 8.1 节的格式参数，缺省时采用基线 Level 1 和单 NAL 模式。
     * @param fmtp SDP 格式参数，可缺省
     * @return 与 SDP 对象解耦的编码参数
     * @throws IllegalArgumentException 格式参数非法或子配置不支持时抛出
     */
    @Override
    public H264Parameters parseParameters(@Nullable FmtpAttributes fmtp) {
        Map<String, String> params = new LinkedHashMap<>();
        if (fmtp != null) {
            params.putAll(fmtp.getParams());
        }
        // 分离已解释参数，其他接收限制保留到匹配阶段。
        String id = params.remove(PROFILE);
        String mode = params.remove(MODE);
        String asymmetry = params.remove(ASYMMETRY);
        Profile profile = Profile.BASELINE;
        Level level = Level.LEVEL_1;
        if (id != null) {
            if (id.length() != 6 || !id.chars().allMatch(HexFormat::isHexDigit)) {
                throw invalid(PROFILE);
            }
            // 六个十六进制字符按网络顺序拆成三个无符号字节。
            int value = HexFormat.fromHexDigits(id);
            int flags = (value >>> 8) & 0xff;
            profile = parseProfile(value >>> 16, flags);
            level = parseLevel(profile, flags, value & 0xff);
        }
        PacketizationMode packetizationMode = parseMode(mode);
        if (asymmetry != null && !"0".equals(asymmetry) && !"1".equals(asymmetry)) {
            throw invalid(ASYMMETRY);
        }
        return new H264Parameters(profile, level, packetizationMode, "1".equals(asymmetry), params);
    }

    /**
     * 将等价的配置组合归一化。
     * @param idc 无符号 8 位 profile_idc
     * @param flags 无符号 8 位 profile-iop
     * @return 对应子配置
     * @throws IllegalArgumentException 未支持该组合时抛出
     */
    private static Profile parseProfile(int idc, int flags) {
        // RFC 6184 表 5 中的 x 位不参与子配置判定，低四位要求为零。
        if ((idc == 0x42 && (flags & 0x4f) == 0x40)
                || (idc == 0x4d && (flags & 0x8f) == 0x80)
                || (idc == 0x58 && (flags & 0xcf) == 0xc0)) {
            return Profile.CONSTRAINED_BASELINE;
        }
        if ((idc == 0x42 && (flags & 0x4f) == 0)
                || (idc == 0x58 && (flags & 0xcf) == 0x80)) {
            return Profile.BASELINE;
        }
        if (idc == 0x4d && (flags & 0xaf) == 0) {
            return Profile.MAIN;
        }
        // High 与 Constrained High 使用独立的约束组合。
        if (idc == 0x64 && (flags == 0 || flags == 0x0c)) {
            return flags == 0 ? Profile.HIGH : Profile.CONSTRAINED_HIGH;
        }
        // 只接受 High 4:4:4 Predictive 的 f400 组合，级别由 parseLevel 单独校验。
        if (((idc << 8) | flags) == Profile.HIGH_444_PREDICTIVE.code) {
            return Profile.HIGH_444_PREDICTIVE;
        }
        throw invalid(PROFILE);
    }

    /**
     * 解析默认级别。
     * @param profile 编码子配置
     * @param flags 配置约束位
     * @param code 无符号 8 位 level_idc
     * @return 规范化级别
     * @throws IllegalArgumentException 级别编码无效时抛出
     */
    private static Level parseLevel(Profile profile, int flags, int code) {
        // RFC 6184 第 8.2.2 节规定基线和主配置的 Level 1b 使用 11 加约束位。
        if (profile.usesConstraintFlag()) {
            if (code == Level.LEVEL_1B.code) {
                throw invalid(PROFILE);
            }
            if (code == Level.LEVEL_1_1.code && (flags & CONSTRAINT_SET_3) != 0) {
                return Level.LEVEL_1B;
            }
        }
        for (Level level : Level.values()) {
            if (code == level.code) {
                return level;
            }
        }
        throw invalid(PROFILE);
    }

    /**
     * 解析协议分包模式。
     * @param mode 可缺省的分包模式编号
     * @return 分包模式
     * @throws IllegalArgumentException 未定义的模式编号
     */
    private static PacketizationMode parseMode(@Nullable String mode) {
        if (mode == null) {
            return PacketizationMode.SINGLE_NAL;
        }
        for (PacketizationMode candidate : PacketizationMode.values()) {
            if (candidate.code.equals(mode)) {
                return candidate;
            }
        }
        throw invalid(MODE);
    }

    /**
     * 记录格式错误，不输出远端原始参数内容。
     * @param key 参数名
     * @return 供调用方抛出的参数异常
     */
    private static IllegalArgumentException invalid(String key) {
        log.warn("H264 格式参数无效或暂不支持，参数名={}", key);
        return new IllegalArgumentException("无效或不支持的 H264 参数：" + key);
    }

    /**
     * 生成独立的 SDP 格式属性。
     * @param parameters 已解析的 H264 参数
     * @return 采用规范化子配置编码的格式属性
     */
    @Override
    public FmtpAttributes toFmtpAttributes(H264Parameters parameters) {
        int profile = parameters.profile().code;
        int level = parameters.level().code;
        // RFC 6184 第 8.2.2 节要求按配置选择 Level 1b 的两种编码之一。
        if (parameters.level() == Level.LEVEL_1B && parameters.profile().usesConstraintFlag()) {
            profile |= CONSTRAINT_SET_3;
            level = Level.LEVEL_1_1.code;
        }
        FmtpAttributes fmtp = explicitAttributes(parameters.levelAsymmetryAllowed() ? "1" : "0",
                parameters.packetizationMode().code, HexFormat.of().toHexDigits((profile << 8) | level, 6));
        parameters.additional().forEach(fmtp.getParams()::putIfAbsent);
        return fmtp;
    }

    /**
     * 保留原始字符串构造接口中显式提供的属性，不推断缺省参数。
     * @param asymmetry 级别不对称许可
     * @param mode 分包模式
     * @param profileLevelId 三字节配置与级别
     * @return 独立的格式属性
     */
    public static FmtpAttributes explicitAttributes(@Nullable String asymmetry, @Nullable String mode,
                                                     @Nullable String profileLevelId) {
        FmtpAttributes fmtp = new FmtpAttributes();
        if (asymmetry != null) {
            fmtp.putParam(ASYMMETRY, asymmetry);
        }
        if (mode != null) {
            fmtp.putParam(MODE, mode);
        }
        if (profileLevelId != null) {
            fmtp.putParam(PROFILE, profileLevelId);
        }
        return fmtp;
    }

    /**
     * 检查同一次协商的级别和配置。
     * @param offer 提议参数
     * @param answer 应答参数
     * @return 应答是否符合提议
     */
    @Override
    public PayloadMatchResult matchOfferAnswer(H264Parameters offer, H264Parameters answer) {
        // RFC 6184 第 8.2.2 节仅在双方都允许非对称时允许应答提高级别。
        boolean asymmetric = offer.levelAsymmetryAllowed() && answer.levelAsymmetryAllowed();
        if (!asymmetric && answer.level().compareTo(offer.level()) > 0) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return matchConfiguration(offer, answer);
    }

    /**
     * 判断已确认的源发送级别是否满足目标接收能力。
     * @param source 源发送参数
     * @param target 目标接收参数
     * @return 不重新分包和转码时的兼容性
     */
    @Override
    public PayloadMatchResult matchForwarding(H264Parameters source, H264Parameters target) {
        // 两条会话各自允许级别不对称也不能突破目标接收上限。
        if (source.level().compareTo(target.level()) > 0) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        return matchConfiguration(source, target);
    }

    /**
     * 检查两个方向都必须遵守的格式约束。
     * @param first 第一份参数
     * @param second 第二份参数
     * @return 额外约束尚未验证时返回待确认
     */
    private static PayloadMatchResult matchConfiguration(H264Parameters first, H264Parameters second) {
        if (first.profile() != second.profile() || first.packetizationMode() != second.packetizationMode()) {
            return PayloadMatchResult.INCOMPATIBLE;
        }
        // 交错模式需要独立的缓冲能力协商，未知参数也不能直接放行。
        if (first.packetizationMode() == PacketizationMode.INTERLEAVED
                || !first.additional().isEmpty() || !second.additional().isEmpty()) {
            return PayloadMatchResult.CONDITIONAL;
        }
        return first.equals(second) ? PayloadMatchResult.EXACT_MATCH : PayloadMatchResult.COMPATIBLE;
    }
}
