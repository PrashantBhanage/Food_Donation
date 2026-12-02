package com.fooddonation.dao.impl;

import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of FoodDonationDao. */
public class FoodDonationDaoImpl implements FoodDonationDao {
    private static final String COLUMNS =
            "donation_id, donor_id, food_name, food_category, quantity, prepared_time, "
                    + "expiry_time, location, status";

    @Override
    public long create(Connection connection, FoodDonation donation) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "INSERT INTO food_donations "
                + "(donor_id,food_name,food_category,quantity,prepared_time,expiry_time,location,status) "
                + "VALUES (?,?,?,?,?,?,?,?)";
        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, donation.getDonorId());
            statement.setString(2, donation.getFoodName());
            statement.setString(3, donation.getFoodCategory());
            statement.setBigDecimal(4, donation.getQuantity());
            statement.setTimestamp(5, Timestamp.valueOf(donation.getPreparedTime()));
            statement.setTimestamp(6, Timestamp.valueOf(donation.getExpiryTime()));
            statement.setString(7, donation.getLocation());
            statement.setString(8, donation.getStatus().name());
            statement.executeUpdate();
            return JdbcSupport.generatedId(statement);
        }
    }

    @Override
    public Optional<FoodDonation> findById(Connection connection, long donationId)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM food_donations WHERE donation_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, donationId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    @Override
    public List<FoodDonation> findByDonorId(Connection connection, long donorId)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS
                + " FROM food_donations WHERE donor_id=? ORDER BY donation_id DESC";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, donorId);
            try (ResultSet results = statement.executeQuery()) {
                return mapAll(results);
            }
        }
    }

    @Override
    public List<FoodDonation> findAll(Connection connection) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM food_donations ORDER BY donation_id DESC";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            return mapAll(results);
        }
    }

    @Override
    public List<FoodDonation> findAvailable(Connection connection, LocalDateTime asOf)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS
                + " FROM food_donations WHERE status=? AND expiry_time>? ORDER BY expiry_time ASC";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, DonationStatus.AVAILABLE.name());
            statement.setTimestamp(2, Timestamp.valueOf(asOf));
            try (ResultSet results = statement.executeQuery()) {
                return mapAll(results);
            }
        }
    }

    @Override
    public List<FoodDonation> searchAvailableByLocation(
            Connection connection, String location, LocalDateTime asOf) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS
                + " FROM food_donations WHERE status=? AND expiry_time>? "
                + "AND LOWER(location) LIKE LOWER(?) ORDER BY expiry_time ASC";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, DonationStatus.AVAILABLE.name());
            statement.setTimestamp(2, Timestamp.valueOf(asOf));
            statement.setString(3, "%" + location.trim() + "%");
            try (ResultSet results = statement.executeQuery()) {
                return mapAll(results);
            }
        }
    }

    @Override
    public int updateStatus(Connection connection, long donationId, DonationStatus status)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "UPDATE food_donations SET status=? WHERE donation_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setLong(2, donationId);
            return statement.executeUpdate();
        }
    }

    @Override
    public int markExpired(Connection connection, LocalDateTime asOf) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "UPDATE food_donations SET status=? "
                + "WHERE status IN (?,?) AND expiry_time<=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, DonationStatus.EXPIRED.name());
            statement.setString(2, DonationStatus.AVAILABLE.name());
            statement.setString(3, DonationStatus.REQUESTED.name());
            statement.setTimestamp(4, Timestamp.valueOf(asOf));
            return statement.executeUpdate();
        }
    }

    private List<FoodDonation> mapAll(ResultSet results) throws SQLException {
        List<FoodDonation> donations = new ArrayList<>();
        while (results.next()) {
            donations.add(map(results));
        }
        return donations;
    }

    private FoodDonation map(ResultSet results) throws SQLException {
        Timestamp prepared = results.getTimestamp("prepared_time");
        Timestamp expiry = results.getTimestamp("expiry_time");
        return new FoodDonation(
                results.getLong("donation_id"),
                results.getLong("donor_id"),
                results.getString("food_name"),
                results.getString("food_category"),
                results.getBigDecimal("quantity"),
                prepared.toLocalDateTime(),
                expiry.toLocalDateTime(),
                results.getString("location"),
                DonationStatus.valueOf(results.getString("status"))
        );
    }
}
