package com.shadowbase.model;

import java.util.List;

public class ShadowBaseMessage {

    private String eventId;
    private String eventType;
    private int id;
    private String operation;
    private String table;
    private String data;
    private String sandboxId;
    private List<String> columns;

    public ShadowBaseMessage() {
    }

    public ShadowBaseMessage(
            int id,
            String operation,
            String table,
            String data
    ) {
        this.id = id;
        this.operation = operation;
        this.table = table;
        this.data = data;
    }

    public ShadowBaseMessage(
            int id,
            String operation,
            String table,
            String data,
            String sandboxId
    ) {
        this.id = id;
        this.operation = operation;
        this.table = table;
        this.data = data;
        this.sandboxId = sandboxId;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public int getId() {
        return id;
    }

    public String getOperation() {
        return operation;
    }

    public String getTable() {
        return table;
    }

    public String getData() {
        return data;
    }

    public String getSandboxId() {
        return sandboxId;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public void setId(int id) {
        this.id = id;
    }

    public void setOperation(String operation) {
        this.operation = operation;
    }

    public void setTable(String table) {
        this.table = table;
    }

    public void setData(String data) {
        this.data = data;
    }

    public void setSandboxId(String sandboxId) {
        this.sandboxId = sandboxId;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns;
    }

    @Override
    public String toString() {
        return "ShadowBaseMessage{" +
                "eventId='" + eventId + '\'' +
                ", eventType='" + eventType + '\'' +
                ", id=" + id +
                ", operation='" + operation + '\'' +
                ", table='" + table + '\'' +
                ", data='" + data + '\'' +
                ", sandboxId='" + sandboxId + '\'' +
                '}';
    }
}