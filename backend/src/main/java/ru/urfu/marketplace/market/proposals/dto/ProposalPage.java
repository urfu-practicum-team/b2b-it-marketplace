package ru.urfu.marketplace.market.proposals.dto;

import java.util.List;

public record ProposalPage(int page, int size, long totalItems, int totalPages, List<MyProposal> items) {}
