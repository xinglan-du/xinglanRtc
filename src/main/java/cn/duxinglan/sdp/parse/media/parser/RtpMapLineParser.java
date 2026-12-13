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
import cn.duxinglan.sdp.entity.rtp.RtpPayload;
import cn.duxinglan.sdp.entity.type.MediaInfoType;
import cn.duxinglan.sdp.parse.media.MediaLineParser;
import lombok.extern.slf4j.Slf4j;

/** 解析媒体行的 rtpmap 属性，媒体类型由所属媒体行提供。 */
@Slf4j
public class RtpMapLineParser extends MediaLineParser {

    public static final String KEY = "rtpmap";


    @Override
    public String[] getLineStartWith() {
        return new String[]{KEY};
    }

    /**
     * 按 RFC 8866 第 6.6 节解析编码名称、时钟频率和可选声道数。
     * @param mediaDescription 所属媒体行
     * @param key 属性名
     * @param value rtpmap 属性值
     * @return 支持该媒体类型并登记载荷时返回 true
     * @throws NumberFormatException 数字字段格式非法时抛出
     * @throws ArrayIndexOutOfBoundsException 缺少必需的编码或时钟字段时抛出
     */
    @Override
    protected boolean parse(MediaDescription mediaDescription, String key, String value) {
        // 仅为音视频媒体行登记 RTP 格式，避免重复存储媒体类型。
        MediaInfoType type = mediaDescription.getInfo().type();
        if (type != MediaInfoType.VIDEO && type != MediaInfoType.AUDIO) {
            log.warn("不支持的媒体类型{}", type);
            return false;
        }
        RtpPayload rtpPayload = new RtpPayload();
        String[] s = value.split(" ");
        rtpPayload.setPayloadType(Integer.parseInt(s[0]));
        String[] split = s[1].split("/");
        rtpPayload.setEncodingName(split[0]);
        rtpPayload.setClockRate(Integer.parseInt(split[1]));
        if (split.length == 3) {
            rtpPayload.setChannels(Integer.parseInt(split[2]));
        }
        mediaDescription.addRtpPayload(rtpPayload);

        return true;
    }
}
