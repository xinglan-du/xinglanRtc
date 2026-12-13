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
package cn.duxinglan.sdp.parse.media.parser;

import cn.duxinglan.sdp.entity.MediaDescription;
import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.rtp.PayloadRole;
import java.util.ArrayList;
import java.util.List;
import cn.duxinglan.sdp.parse.media.MediaLineParser;
import lombok.extern.slf4j.Slf4j;

/** 解析 SDP 格式属性，按载荷角色区分 RED 列表、RTX 关联与普通键值参数。 */
@Slf4j
public class FmtpLineParser extends MediaLineParser {

    public static final String KEY = "fmtp";


    @Override
    public String[] getLineStartWith() {
        return new String[]{KEY};
    }

    /**
     * 解析完整格式声明后再更新媒体行。
     * @param mediaDescription 所属媒体行
     * @param key 属性名
     * @param value PT 和格式文本
     * @return 声明完整且对应 PT 已登记时为 true
     */
    @Override
    protected boolean parse(MediaDescription mediaDescription, String key, String value) {
        String[] parts = value.trim().split("\\s+", 2);
        if (parts.length != 2) {
            log.debug("fmtp 缺少 PT 或格式参数");
            return false;
        }
        try {
            int pt = parsePayloadType(parts[0]);
            RtpPayload payload = mediaDescription.getRtpPayloads().get(pt);
            if (payload == null) {
                log.debug("fmtp 未找到对应的 rtpmap，pt={}", pt);
                return false;
            }
            FmtpAttributes fmtp = new FmtpAttributes();
            // RED 可包含单个 PT 或多个重复 PT，不能只凭是否含斜线判断。
            if (payload.role() == PayloadRole.RED) {
                List<Integer> types = new ArrayList<>();
                for (String token : parts[1].split("/", -1)) {
                    types.add(parsePayloadType(token.trim()));
                }
                fmtp.setRedPayloadTypes(List.copyOf(types));
            } else {
                // 只切分第一个等号，保留 Base64 尾部填充和参数值中的斜线。
                for (String field : parts[1].split(";")) {
                    String[] pair = field.trim().split("=", 2);
                    if (pair.length != 2 || pair[0].isBlank() || pair[1].isBlank()) {
                        log.debug("fmtp 键值格式无效，pt={}", pt);
                        return false;
                    }
                    String name = pair[0].trim();
                    String parameter = pair[1].trim();
                    if (payload.role() == PayloadRole.RTX && "apt".equalsIgnoreCase(name)) {
                        if (fmtp.getAssociatedPayloadType() != null) {
                            log.debug("RTX 重复声明 apt，pt={}", pt);
                            return false;
                        }
                        fmtp.setAssociatedPayloadType(parsePayloadType(parameter));
                    } else {
                        fmtp.putParam(name, parameter);
                    }
                }
            }
            payload.setFmtp(fmtp);
            return true;
        } catch (NumberFormatException e) {
            log.debug("fmtp 存在非法载荷编号");
            return false;
        }
    }

    /**
     * 解析 RTP 的 7 位无符号 PT。
     * @param token 十进制文本
     * @return 0 至 127 的载荷编号
     * @throws NumberFormatException 文本非数字或超出范围时抛出
     */
    private static int parsePayloadType(String token) {
        if (token.isEmpty() || token.length() > 3 || !token.chars().allMatch(c -> c >= '0' && c <= '9')) {
            log.debug("载荷编号不是有效的十进制 PT");
            throw new NumberFormatException("非法 PT");
        }
        int pt = Integer.parseInt(token);
        if (pt > 127) {
            log.debug("载荷编号超出 7 位范围，pt={}", pt);
            throw new NumberFormatException("PT 越界");
        }
        return pt;
    }
}
