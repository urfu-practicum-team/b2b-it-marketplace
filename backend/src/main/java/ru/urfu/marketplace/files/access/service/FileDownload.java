package ru.urfu.marketplace.files.access.service;

import org.springframework.core.io.Resource;

public record FileDownload(String originalName, Resource content) {}
