package com.fooddonation.dao.impl;

import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of DonationRequestDao. */
public class DonationRequestDaoImpl implements DonationRequestDao {
    private static final String COLUMNS =
            "request_id, donation_id, receiver_id, request_date, status";

    @Override
    public long create(Connection connection, DonationRequest request) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "INSERT INTO donation_requests (donation_id,receiver_id,status) VALUES (?,?,?)";
        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, request.getDonationId());
            statement.setLong(2, request.getReceiverId());
            statement.setString(3, request.getStatus().name());
            statement.executeUpdate();
            return JdbcSupport.generatedId(statement);
        }
    }

    @Override
    public Optional<DonationRequest> findById(Connection connection, long requestId)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM donation_requests WHERE request_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, requestId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    @Override
    public List<DonationRequest> findByDonationId(Connection connection, long donationId)
            throws SQLException {
        String sql = "SELECT " + COLUMNS
                + " FROM donation_requests WHERE donation_id=? ORDER BY request_date DESC";
        return findMany(connection, sql, donationId);
    }

    @Override
    public List<DonationRequest> findByReceiverId(Connection connection, long receiverId)
            throws SQLException {
        String sql = "SELECT " + COLUMNS
                + " FROM donation_requests WHERE receiver_id=? ORDER BY request_date DESC";
        return findMany(connection, sql, receiverId);
    }

    @Override
    public List<DonationRequest> findAll(Connection connection) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM donation_requests ORDER BY request_date DESC";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            return mapAll(results);
        }
    }

    @Override
    public int updateStatus(Connection connection, long requestId, RequestStatus status)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "UPDATE donation_requests SET status=? WHERE request_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setLong(2, requestId);
            return statement.executeUpdate();
        }
    }

    @Override
    public int rejectOtherPendingRequests(
            Connection connection, long donationId, long acceptedRequestId) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "UPDATE donation_requests SET status=? "
                + "WHERE donation_id=? AND request_id<>? AND status=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, RequestStatus.REJECTED.name());
            statement.setLong(2, donationId);
            statement.setLong(3, acceptedRequestId);
            statement.setString(4, RequestStatus.PENDING.name());
            return statement.executeUpdate();
        }
    }

    private List<DonationRequest> findMany(Connection connection, String sql, long id)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet results = statement.executeQuery()) {
                return mapAll(results);
            }
        }
    }

    private List<DonationRequest> mapAll(ResultSet results) throws SQLException {
        List<DonationRequest> requests = new ArrayList<>();
        while (results.next()) {
            requests.add(map(results));
        }
        return requests;
    }

    private DonationRequest map(ResultSet results) throws SQLException {
        Timestamp requested = results.getTimestamp("request_date");
        return new DonationRequest(
                results.getLong("request_id"),
                results.getLong("donation_id"),
                results.getLong("receiver_id"),
                requested.toLocalDateTime(),
                RequestStatus.valueOf(results.getString("status"))
        );
    }
}
