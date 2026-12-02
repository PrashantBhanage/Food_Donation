package com.fooddonation.dao;

import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Database operations for food donations. */
public interface FoodDonationDao {
    long create(Connection connection, FoodDonation donation) throws SQLException;
    Optional<FoodDonation> findById(Connection connection, long donationId) throws SQLException;
    List<FoodDonation> findByDonorId(Connection connection, long donorId) throws SQLException;
    List<FoodDonation> findAll(Connection connection) throws SQLException;

    /** Return only AVAILABLE donations whose expiry time is later than asOf. */
    List<FoodDonation> findAvailable(Connection connection, LocalDateTime asOf) throws SQLException;

    /** Location search must also exclude donations expired at or before asOf. */
    List<FoodDonation> searchAvailableByLocation(Connection connection, String location,
                                                  LocalDateTime asOf) throws SQLException;

    int updateStatus(Connection connection, long donationId, DonationStatus status) throws SQLException;

    /** Mark expired AVAILABLE or REQUESTED donations as EXPIRED. */
    int markExpired(Connection connection, LocalDateTime asOf) throws SQLException;
}
