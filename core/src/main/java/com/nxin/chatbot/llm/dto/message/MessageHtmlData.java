package com.nxin.chatbot.llm.dto.message;


import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

import java.util.List;

@XmlType(propOrder = { "accountid", "archiveId", "messagetype", "message" })
@XmlRootElement(name = "data")
public class MessageHtmlData {

	private String accountid;

	private String archiveId;

	private String messagetype;

	private List<MessageHtml> message;

	public String getAccountid() {
		return accountid;
	}

	public void setAccountid(String accountid) {
		this.accountid = accountid;
	}

	public String getArchiveId() {
		return archiveId;
	}

	public void setArchiveId(String archiveId) {
		this.archiveId = archiveId;
	}

	public String getMessagetype() {
		return messagetype;
	}

	public void setMessagetype(String messagetype) {
		this.messagetype = messagetype;
	}

	@XmlElementWrapper(name = "messages")
	@XmlElement(name = "message")
	public List<MessageHtml> getMessage() {
		return message;
	}

	public void setMessage(List<MessageHtml> message) {
		this.message = message;
	}

	public MessageHtmlData() {

	}

	public MessageHtmlData(String accountId, String archiveId, String messageType,
                           List<MessageHtml> message) {
		super();
		this.accountid = accountId;
		this.archiveId = archiveId;
		this.messagetype = messageType;
		this.message = message;
	}

}
