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
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 管理发布、订阅和绑定生命周期，不参与逐包媒体处理。
 * 媒体发布、订阅和转发关系的变更由同一把锁保护；会话操作采用异步入口，禁止持锁等待会话执行器。
 */
@Slf4j
public class DefaultRouter implements Router {
    /** 媒体转发关系的更新锁，保护绑定登记、取消及创建结果确认。 */
    private final Object lock = new Object();
    /** 各会话发布的流，所有访问受 lock 保护。 */
    private final Map<String, Set<MediaStream>> streams = new HashMap<>();
    /** 当前订阅会话的异步消费者工厂，受 lock 保护。 */
    private final Map<String, MediaSinkFactory> factories = new HashMap<>();
    /** 已登记绑定，Binding 对象身份同时作为迟到回调的版本标记。 */
    private final Map<BindingKey, Binding> bindings = new HashMap<>();

    /**
     * 幂等发布媒体流并补齐订阅绑定。
     * @param sessionId 发布会话
     * @param stream 发布流
     */
    @Override
    public void publish(String sessionId, MediaStream stream) {
        synchronized (lock) {
            streams.computeIfAbsent(sessionId, ignored -> new HashSet<>()).add(stream);
            factories.forEach((subscriber, factory) -> {
                if (!subscriber.equals(sessionId)) bind(new BindingKey(sessionId, stream, subscriber), factory);
            });
        }
    }

    /**
     * 幂等订阅已有流，异步创建 Consumer。
     * @param sessionId 订阅会话
     * @param sinkFactory 所属会话工厂
     */
    @Override
    public void subscribe(String sessionId, MediaSinkFactory sinkFactory) {
        synchronized (lock) {
            MediaSinkFactory previous = factories.put(sessionId, sinkFactory);
            if (previous != null && previous != sinkFactory) {
                removeBindings(key -> key.subscriber().equals(sessionId));
            }
            streams.forEach((publisher, published) -> {
                if (!publisher.equals(sessionId)) {
                    for (MediaStream stream : published) bind(new BindingKey(publisher, stream, sessionId), sinkFactory);
                }
            });
        }
    }

    /**
     * 登记异步创建事务，失败或取消后不保留消费者。
     * @param key 唯一绑定键
     * @param factory 目标会话工厂
     */
    private void bind(BindingKey key, MediaSinkFactory factory) {
        if (bindings.containsKey(key)) return;
        Binding binding = new Binding();
        bindings.put(key, binding);
        try {
            factory.createMediaSinkAsync(key.stream()).whenComplete((sink, failure) -> {
                synchronized (lock) {
                    // 取消并重建后同键可能已有新绑定，旧回调不得覆盖它
                    if (bindings.get(key) != binding) {
                        if (sink != null) sink.close();
                        return;
                    }
                    if (failure != null || sink == null) {
                        bindings.remove(key);
                        if (sink != null) sink.close();
                        if (failure != null) log.warn("创建订阅失败，publisher:{}, subscriber:{}",
                                key.publisher(), key.subscriber(), failure);
                        return;
                    }
                    binding.sink = sink;
                    key.stream().addSinkAsync(sink).whenComplete((attached, attachFailure) -> {
                        synchronized (lock) {
                            if (bindings.get(key) != binding || attachFailure != null || !Boolean.TRUE.equals(attached)) {
                                bindings.remove(key, binding);
                                sink.close();
                                key.stream().removeSink(sink);
                                if (attachFailure != null) log.warn("挂载订阅失败，subscriber:{}", key.subscriber(), attachFailure);
                            }
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            bindings.remove(key);
            log.warn("提交订阅失败，publisher:{}, subscriber:{}", key.publisher(), key.subscriber(), e);
        }
    }

    /**
     * 停止发布并关闭关联消费者。
     * @param sessionId 发布会话
     * @param stream 目标流
     */
    @Override
    public void unpublish(String sessionId, MediaStream stream) {
        synchronized (lock) {
            Set<MediaStream> published = streams.get(sessionId);
            if (published != null) {
                published.remove(stream);
                if (published.isEmpty()) streams.remove(sessionId);
            }
            removeBindings(key -> key.publisher().equals(sessionId) && key.stream() == stream);
        }
    }

    /**
     * 取消指定会话中的一个订阅。
     * @param sessionId 订阅会话
     * @param mediaSink 目标消费者
     */
    @Override
    public void unSubscribe(String sessionId, MediaSink mediaSink) {
        synchronized (lock) {
            removeBindings(key -> key.subscriber().equals(sessionId) && bindings.get(key).sink == mediaSink);
        }
    }

    /**
     * 移除会话的全部媒体发布、订阅和转发关系，包括仍在创建的绑定。
     * @param sessionId 关闭会话
     */
    @Override
    public void removeSession(String sessionId) {
        synchronized (lock) {
            factories.remove(sessionId);
            streams.remove(sessionId);
            removeBindings(key -> key.publisher().equals(sessionId) || key.subscriber().equals(sessionId));
        }
    }

    /**
     * 持锁取消绑定，向源、目标会话投递清理。
     * @param predicate 待移除绑定条件
     */
    private void removeBindings(java.util.function.Predicate<BindingKey> predicate) {
        for (BindingKey key : new HashSet<>(bindings.keySet())) {
            if (!predicate.test(key)) continue;
            Binding binding = bindings.remove(key);
            if (binding.sink != null) {
                // 先关闭入口，使尚未从源会话移除的 sink 也拒绝新媒体
                binding.sink.close();
                key.stream().removeSink(binding.sink);
            }
        }
    }

    /** @return 当前有效和创建中的绑定数量 */
    public int getBindingCount() {
        synchronized (lock) { return bindings.size(); }
    }

    /**
     * 发布流和订阅会话共同决定唯一绑定。
     * @param publisher 发布会话
     * @param stream 发布流实例
     * @param subscriber 订阅会话
     */
    private record BindingKey(String publisher, MediaStream stream, String subscriber) { }

    /** 一次绑定的创建身份及结果，仅在媒体转发关系的更新锁内访问。 */
    private static final class Binding {
        /** 创建完成的接收端，创建中为空。 */
        private MediaSink sink;
    }
}
