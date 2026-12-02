package com.fooddonation.models;

import com.fooddonation.models.enums.RequestStatus;

import java.time.LocalDateTime;

/** Represents a receiver's request for one food donation. */
public class DonationRequest {
    private long requestId;
    private long donationId;
    private long receiverId;
    private LocalDateTime requestDate;
    private RequestStatus status;

    public DonationRequest() {
    }

    public DonationRequest(long requestId, long donationId, long receiverId,
                           LocalDateTime requestDate, RequestStatus status) {
        this.requestId = requestId;
        this.donationId = donationId;
        this.receiverId = receiverId;
        this.requestDate = requestDate;
        this.status = status;
    }

    /** Constructor for a new request whose database ID and date are generated on insert. */
    public DonationRequest(long donationId, long receiverId) {
        this(0L, donationId, receiverId, null, RequestStatus.PENDING);
    }

    public long getRequestId() { return requestId; }
    public void setRequestId(long requestId) { this.requestId = requestId; }
    public long getDonationId() { return donationId; }
    public void setDonationId(long donationId) { this.donationId = donationId; }
    public long getReceiverId() { return receiverId; }
    public void setReceiverId(long receiverId) { this.receiverId = receiverId; }
    public LocalDateTime getRequestDate() { return requestDate; }
    public void setRequestDate(LocalDateTime requestDate) { this.requestDate = requestDate; }
    public RequestStatus getStatus() { return status; }
    public void setStatus(RequestStatus status) { this.status = status; }
}
