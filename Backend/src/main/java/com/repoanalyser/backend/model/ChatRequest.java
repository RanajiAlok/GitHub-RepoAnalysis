package com.repoanalyser.backend.model;

import lombok.Data;
import java.util.List;
import java.util.Map;

@Data
public class ChatRequest {

    private List<Map<String, String>> messages;
    private String repoContext;

}