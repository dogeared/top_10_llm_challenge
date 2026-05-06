package dev.dogeared.model;

public class ProofResponseDto {

    private String claimId;
    private String claimToken;

    public ProofResponseDto() {}

    public ProofResponseDto(String claimId, String claimToken) {
        this.claimId = claimId;
        this.claimToken = claimToken;
    }

    public String getClaimId() {
        return claimId;
    }

    public void setClaimId(String claimId) {
        this.claimId = claimId;
    }

    public String getClaimToken() {
        return claimToken;
    }

    public void setClaimToken(String claimToken) {
        this.claimToken = claimToken;
    }
}