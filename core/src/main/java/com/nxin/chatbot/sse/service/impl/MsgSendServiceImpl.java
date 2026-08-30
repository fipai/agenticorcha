package com.nxin.chatbot.sse.service.impl;

import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.MsgSendService;
import com.nxin.chatbot.sse.support.SseChannelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

/**
 * 消息推送
 *
 * @author slj
 * @date 2022/09/26 17:14
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class MsgSendServiceImpl implements MsgSendService {
    private final RedissonClient redissonClient;

    /**
     * 消息推送 chat channel
     *
     * @param publishDTO 消息体
     */
    @Override
    public void publishMessage(PublishDTO publishDTO, SSEChannel channel) {
        // 持久化数据到db（由于Redis的发布订阅模式，可能存在消息丢失风险，且实时站内信只会发送给在线的用户，
        // 未在线的用户登录后也需要看到离线期间的站内信，以及站内信管理功能的需要，所以站内信数据需要持久化）
        Scope scope = publishDTO.getScope();
        if (scope == Scope.EVERYONE) {
//            publishDTO.setTitle("广播消息: " + publishDTO.getTitle());
//            // 向所有在线用户发送实时站内信
//            redissonClient.getTopic("inbox_broadcast_msg_topic").publish(publishDTO);
        }
        else if (scope == Scope.STUDIO) {
            //工作室、频道等

        }
        else if (scope == Scope.USER) {
            String topic = SseChannelRegistry.topicPrefix(channel) + publishDTO.getTarget();
            redissonClient.getTopic(topic).publish(publishDTO);
        }

    }

}
