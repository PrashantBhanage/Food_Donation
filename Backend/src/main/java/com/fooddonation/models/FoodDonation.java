package com.fooddonation.models;

import com.fooddonation.models.enums.DonationStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Represents food offered by a donor for collection. */
public class FoodDonation {
    private long donationId;
    private long donorId;
    private String foodName;
    private String foodCategory;
    private BigDecimal quantity;
    private LocalDateTime preparedTime;
    private LocalDateTime expiryTime;
    private String location;
    private DonationStatus status;

    public FoodDonation() {
    }

    public FoodDonation(long donationId, long donorId, String foodName,
                        String foodCategory, BigDecimal quantity,
                        LocalDateTime preparedTime, LocalDateTime expiryTime,
                        String location, DonationStatus status) {
        this.donationId = donationId;
        this.donorId = donorId;
        this.foodName = foodName;
        this.foodCategory = foodCategory;
        this.quantity = quantity;
        this.preparedTime = preparedTime;
        this.expiryTime = expiryTime;
        this.location = location;
        this.status = status;
    }

    /** Constructor for a new donation whose database ID has not been generated yet. */
    public FoodDonation(long donorId, String foodName, String foodCategory,
                        BigDecimal quantity, LocalDateTime preparedTime,
                        LocalDateTime expiryTime, String location) {
        this(0L, donorId, foodName, foodCategory, quantity, preparedTime,
                expiryTime, location, DonationStatus.AVAILABLE);
    }

    public long getDonationId() { return donationId; }
    public void setDonationId(long donationId) { this.donationId = donationId; }
    public long getDonorId() { return donorId; }
    public void setDonorId(long donorId) { this.donorId = donorId; }
    public String getFoodName() { return foodName; }
    public void setFoodName(String foodName) { this.foodName = foodName; }
    public String getFoodCategory() { return foodCategory; }
    public void setFoodCategory(String foodCategory) { this.foodCategory = foodCategory; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
    public LocalDateTime getPreparedTime() { return preparedTime; }
    public void setPreparedTime(LocalDateTime preparedTime) { this.preparedTime = preparedTime; }
    public LocalDateTime getExpiryTime() { return expiryTime; }
    public void setExpiryTime(LocalDateTime expiryTime) { this.expiryTime = expiryTime; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public DonationStatus getStatus() { return status; }
    public void setStatus(DonationStatus status) { this.status = status; }
}
