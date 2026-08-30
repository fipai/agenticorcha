package com.nxin.chatbot.action.domain;

import java.util.Objects;

/**
 * 用户 Dto
 *
 * @author slj
 * @date 2023/07/20 17:15
 **/
public class PersonDto {

    private String name;
    private Long boId;

    public PersonDto(String name, Long boId) {
        this.name = name;
        this.boId = boId;
    }

    public PersonDto() {
    }



    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getBoId() {
        return boId;
    }

    public void setBoId(Long boId) {
        this.boId = boId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PersonDto)) {
            return false;
        }
        PersonDto personDto = (PersonDto) o;
        return getName().equals(personDto.getName()) && getBoId().equals(personDto.getBoId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getName(), getBoId());
    }

    @Override
    public String toString() {
        return "PersonDto{" +
                "name='" + name + '\'' +
                ", boId=" + boId +
                '}';
    }
}
