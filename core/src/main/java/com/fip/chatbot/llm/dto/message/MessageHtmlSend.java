package com.nxin.chatbot.llm.dto.message;


import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import java.util.List;


@XmlRootElement(name = "MessageSend")
@XmlType(propOrder={"sendSort", "sendType", "objectiveId", "messageType", "messageData", "messageSendDescribe"})
public class MessageHtmlSend {

	private String sendSort;

	private String sendType;

	private String objectiveId;

	private String messageType;

	private List<MessageHtmlData> messageData;

	private String messageSendDescribe;

	public String getSendSort() {
		return sendSort;
	}

	public void setSendSort(String sendSort) {
		this.sendSort = sendSort;
	}

	public String getSendType() {
		return sendType;
	}

	public void setSendType(String sendType) {
		this.sendType = sendType;
	}

	public String getObjectiveId() {
		return objectiveId;
	}

	public void setObjectiveId(String objectiveId) {
		this.objectiveId = objectiveId;
	}

	public String getMessageType() {
		return messageType;
	}

	public void setMessageType(String messageType) {
		this.messageType = messageType;
	}

	@XmlElementWrapper(name="message")
	@XmlElement(name="data")
	public List<MessageHtmlData> getMessageData() {
		return messageData;
	}

	public void setMessageData(List<MessageHtmlData> messageData) {
		this.messageData = messageData;
	}

	public String getMessageSendDescribe() {
		return messageSendDescribe;
	}

	public void setMessageSendDescribe(String messageSendDescribe) {
		this.messageSendDescribe = messageSendDescribe;
	}

	public MessageHtmlSend(String sendSort, String sendType, String objectiveId,
                           String messageType, List<MessageHtmlData> messageData,
                           String messageSendDescribe) {
		super();
		this.sendSort = sendSort;
		this.sendType = sendType;
		this.objectiveId = objectiveId;
		this.messageType = messageType;
		this.messageData = messageData;
		this.messageSendDescribe = messageSendDescribe;
	}

	public MessageHtmlSend(){
		
	}

}
