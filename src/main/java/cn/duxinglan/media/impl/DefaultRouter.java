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
package cn.duxinglan.media.impl;

import cn.duxinglan.media.core.stream.MediaSink;
import cn.duxinglan.media.core.stream.MediaSinkFactory;
import cn.duxinglan.media.core.stream.MediaStream;
import cn.duxinglan.media.core.stream.Router;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 默认路由器实现，用于处理媒体流的发布、订阅以及取消发布和取消订阅操作。
 * 该实现提供了对多个媒体流的管理功能，允许通过会话 ID 关联订阅者和发布者，
 * 并在订阅者和发布者之间分发媒体流。
 */
public class DefaultRouter implements Router {

    private final Object lock = new Object();

    private Map<String, List<MediaStream>> streams = new ConcurrentHashMap<>();

    private Map<String, MediaSinkFactory> sinkFactories = new ConcurrentHashMap<>();

    public void publish(String sessionId, MediaStream stream) {

        List<MediaStream> mediaStreams = streams.computeIfAbsent(sessionId, k -> new ArrayList<>());
        if (mediaStreams.contains(stream)) {
            return;
        }
        mediaStreams.add(stream);
        synchronized (lock) {
            for (Map.Entry<String, MediaSinkFactory> stringListEntry : sinkFactories.entrySet()) {
                if (sessionId.equals(stringListEntry.getKey())) {
                    continue;
                }
                MediaSink mediaSink = stringListEntry.getValue().createMediaSink(stream);
                stream.addSink(mediaSink);
            }

        }

    }

    @Override
    public void unpublish(String sessionId, MediaStream stream) {
        List<MediaStream> mediaStreams = streams.computeIfPresent(sessionId, (k, v) -> {
            v.remove(stream);
            return v;
        });


    }

    @Override
    public void subscribe(String sessionId, MediaSinkFactory sinkFactory) {
        sinkFactories.put(sessionId, sinkFactory);
        synchronized (lock) {
            for (Map.Entry<String, List<MediaStream>> stringListEntry : streams.entrySet()) {
                String key = stringListEntry.getKey();
                if (sessionId.equals(key)) {
                    continue;
                }

                List<MediaStream> value = stringListEntry.getValue();
                for (MediaStream mediaStream : value) {
                    MediaSink mediaSink = sinkFactory.createMediaSink(mediaStream);
                    mediaStream.addSink(mediaSink);
                }
            }

        }
    }

    @Override
    public void unSubscribe(String sessionId, MediaSink mediaSink) {
        streams.values()
                .stream()
                .flatMap((Function<List<MediaStream>, Stream<MediaStream>>) Collection::stream)
                .forEach(mediaStream -> mediaStream.removeSink(mediaSink));

    }


}
