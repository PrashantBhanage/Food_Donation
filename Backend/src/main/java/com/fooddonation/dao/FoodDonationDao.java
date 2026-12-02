package com.fooddonation.dao;

import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface FoodDonationDao {
    long create(Connection connection, FoodDonation donation) throws SQLException;
    Optional<FoodDonation> findById(Connection connection, long donationId) throws SQLException;
    Optional<FoodDonation> findByIdForUpdate(Connection connection, long donationId) throws SQLException;
    List<FoodDonation> findByDonorId(Connection connection, long donorId) throws SQLException;
    List<FoodDonation> findAll(Connection connection) throws SQLException;
    /** Includes AVAILABLE and REQUESTED donations whose expiry is later than asOf. */
    List<FoodDonation> findAvailable(Connection connection, LocalDateTime asOf) throws SQLException;
    List<FoodDonation> searchAvailableByLocation(Connection connection, String location,
                                                  LocalDateTime asOf) throws SQLException;
    int updateStatus(Connection connection, long donationId, DonationStatus status) throws SQLException;
    int markExpired(Connection connection, LocalDateTime asOf) throws SQLException;
}
