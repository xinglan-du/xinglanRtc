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
package cn.duxinglan.sdp.parse;

import cn.duxinglan.sdp.entity.MediaDescription;
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import java.util.LinkedHashMap;
import java.util.Map;
import cn.duxinglan.sdp.entity.SessionDescription;
import cn.duxinglan.sdp.parse.media.MediaParser;
import cn.duxinglan.sdp.parse.session.SessionParser;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

/**
 * SdpParser类用于解析会话描述协议（SDP）格式的字符串，将其转化为
 * Java对象 {@link SessionDescription} 的实例。
 * <p>
 * 该类提供了一个静态方法，用于将 SDP 内容解析为会话级别和媒体级别的结构化数据。
 * 在解析过程中，支持对会话描述和媒体描述进行分类处理。
 * <p>
 * 使用场景：
 * - 解析 SDP 格式字符串以提取会话和媒体内容。
 * - 在实时通信框架中，用于支持会话协商和媒体协商。
 * - 用于 WebRTC、音视频会议服务器等系统中解析 SDP 数据。
 * <p>
 * 注意事项：
 * - 当输入的 SDP 字符串为空或格式不符时，将会抛出 {@link SdpParseException} 异常。
 * - 解析过程中未识别的行将被记录为警告日志。
 * <p>
 * 特性：
 * - 支持多媒体描述的解析，自动处理媒体描述的切换。
 * - 使用枚举 {@link SdpParseState} 分别处理会话和媒体两种解析状态。
 * - 解析完成后，返回完整的 {@link SessionDescription} 对象。
 */
@Slf4j
public class SdpParser {

    /**
     * 解析会话和媒体属性，按媒体行中的格式清单确认 RTP 顺序。
     * @param sdp 远端 SDP 文本
     * @return 解析完成的会话描述
     * @throws SdpParseException SDP 为空时抛出
     */
    public static SessionDescription parse(String sdp) {
        if (StringUtils.isBlank(sdp)) {
            log.warn("无法解析空 SDP");
            throw new SdpParseException("SDP is empty");
        }
        SdpParseState state = SdpParseState.SESSION;

        SessionDescription sessionDescription = new SessionDescription();
        MediaDescription currentMediaDescription = null;
        String mediaLine = "";
        String[] lines = sdp.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("m=")) {
                if (currentMediaDescription != null) {
                    orderPayloads(currentMediaDescription, mediaLine);
                }
                mediaLine = line;
                currentMediaDescription = new MediaDescription();
                sessionDescription.addMediaDescription(currentMediaDescription);
                state = SdpParseState.MEDIA;
            }
            boolean isResolve = switch (state) {
                case SESSION -> SessionParser.parse(sessionDescription, line);
                case MEDIA -> MediaParser.parse(currentMediaDescription, line);
            };

            if (!isResolve) {
                log.debug("当前数据行未解析:{}", line);
            }
        }


        // 最后一行没有下一条 m= 触发收尾。
        if (currentMediaDescription != null) {
            orderPayloads(currentMediaDescription, mediaLine);
        }
        return sessionDescription;
    }


    /**
     * 排除仅在属性中出现的 PT，不将 rtpmap 的行序当作接收优先级。
     * @param media 已读取全部属性的媒体描述
     * @param line 原始 m= 行
     */
    private static void orderPayloads(MediaDescription media, String line) {
        // RFC 3264 第 5.1 节：前三列是类型、端口和传输协议，其后依次为格式编号。
        String[] fields = line.split("\\s+");
        Map<Integer, RtpPayload> ordered = new LinkedHashMap<>();
        for (int i = 3; i < fields.length; i++) {
            String field = fields[i];
            if (field.length() > 3 || !field.chars().allMatch(c -> c >= '0' && c <= '9')) {
                continue;
            }
            int pt = Integer.parseInt(field);
            RtpPayload payload = media.getRtpPayloads().get(pt);
            if (payload != null && pt <= 127) {
                ordered.put(pt, payload);
            }
        }
        media.setRtpPayloads(ordered);
    }

    public enum SdpParseState {
        SESSION,
        MEDIA
    }
}
