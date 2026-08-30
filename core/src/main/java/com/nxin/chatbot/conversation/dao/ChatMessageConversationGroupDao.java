package com.nxin.chatbot.conversation.dao;

import com.nxin.chatbot.conversation.domain.ChatMessageConversationGroup;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatMessageConversationGroupDao {
    int insertSelective(ChatMessageConversationGroup record);

    int updateByPrimaryKeySelective(ChatMessageConversationGroup record);

    ChatMessageConversationGroup selectByPrimaryKey(Long id);

    int getGroupListCountTotal(ChatMessageConversationGroup record);

    List<ChatMessageConversationGroup> getGroupList(ChatMessageConversationGroup record);

    ChatMessageConversationGroup selectByName(ChatMessageConversationGroup record);
}
