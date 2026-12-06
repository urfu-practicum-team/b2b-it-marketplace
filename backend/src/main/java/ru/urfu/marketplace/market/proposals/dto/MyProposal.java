package ru.urfu.marketplace.market.proposals.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

public record MyProposal(@JsonUnwrapped ProposalResponse proposal, String orderTitle, String orderStatus) {}
