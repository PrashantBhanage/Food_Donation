(() => {
  "use strict";

  const TOKEN_KEY = "shareplate.accessToken";
  const state = {
    token: sessionStorage.getItem(TOKEN_KEY),
    user: null,
    view: "overview",
    searchLocation: "",
    roleFilter: "",
    modalDonationId: null
  };

  const $ = (selector, root = document) => root.querySelector(selector);
  const viewContent = $("#view-content");
  const modalRoot = $("#modal-root");

  const NAVIGATION = {
    DONOR: [
      { id: "overview", label: "Overview", icon: "◫" },
      { id: "donations", label: "My donations", icon: "▤" },
      { id: "create", label: "Create donation", icon: "+" },
      { id: "history", label: "Donation history", icon: "↗" },
      { id: "feedback", label: "Feedback", icon: "✳" }
    ],
    RECEIVER: [
      { id: "overview", label: "Overview", icon: "◫" },
      { id: "browse", label: "Find food", icon: "⌕" },
      { id: "requests", label: "My requests", icon: "▤" },
      { id: "feedback", label: "Feedback", icon: "✳" }
    ],
    ADMIN: [
      { id: "overview", label: "Overview", icon: "◫" },
      { id: "users", label: "Users", icon: "♙" },
      { id: "donations", label: "All donations", icon: "▤" },
      { id: "requests", label: "Requests", icon: "↗" },
      { id: "feedback", label: "Feedback", icon: "✳" }
    ]
  };

  const TITLES = {
    overview: "Your overview",
    donations: "My donations",
    create: "Create a donation",
    history: "Donation history",
    browse: "Find available food",
    requests: "Donation requests",
    users: "Community accounts",
    feedback: "Community feedback"
  };

  function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, character => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[character]);
  }

  function formatDate(value) {
    if (!value) return "—";
    // API LocalDateTime values are UTC wall-clock values without a zone suffix.
    const hasZone = /(?:Z|[+-]\\d{2}:\\d{2})$/i.test(value);
    const date = new Date(hasZone ? value : value + "Z");
    if (Number.isNaN(date.getTime())) return escapeHtml(value);
    return new Intl.DateTimeFormat(undefined, {
      day: "numeric", month: "short", year: "numeric",
      hour: "numeric", minute: "2-digit"
    }).format(date);
  }

  function formatNumber(value) {
    return new Intl.NumberFormat().format(Number(value || 0));
  }

  function statusPill(status) {
    const clean = String(status || "UNKNOWN").toUpperCase();
    return '<span class="status status-' + escapeHtml(clean.toLowerCase()) + '">' +
      escapeHtml(clean.replaceAll("_", " ")) + "</span>";
  }

  function toast(message, kind = "success") {
    const region = $("#toast-region");
    const node = document.createElement("div");
    node.className = "toast toast-" + kind;
    node.textContent = message;
    region.append(node);
    window.setTimeout(() => node.remove(), 4200);
  }

  async function api(path, options = {}) {
    const headers = { Accept: "application/json", ...(options.headers || {}) };
    if (state.token) headers.Authorization = "Bearer " + state.token;
    if (options.body !== undefined) headers["Content-Type"] = "application/json";

    let response;
    try {
      response = await fetch(path, { ...options, headers });
    } catch {
      throw new Error("Cannot reach the server. Check that the backend is running.");
    }

    const raw = await response.text();
    let payload = null;
    if (raw) {
      try { payload = JSON.parse(raw); }
      catch { payload = { message: raw }; }
    }
    if (!response.ok) {
      if (response.status === 401 && state.token) {
        clearSession();
        showAuth("login");
      }
      throw new Error(payload?.message || "Request failed (" + response.status + ").");
    }
    return payload;
  }

  function clearSession() {
    state.token = null;
    state.user = null;
    sessionStorage.removeItem(TOKEN_KEY);
  }

  function showAuth(mode = "login") {
    $("#app-screen").hidden = true;
    $("#auth-screen").hidden = false;
    const register = mode === "register";
    $("#login-form").hidden = register;
    $("#register-form").hidden = !register;
    $("#auth-title").textContent = register ? "Join the community." : "Good to see you.";
    $("#auth-subtitle").textContent = register
      ? "Create an account and put surplus food to good use."
      : "Sign in to continue making a difference.";
  }

  function showWorkspace() {
    $("#auth-screen").hidden = true;
    $("#app-screen").hidden = false;
    const name = state.user?.name || "Member";
    const role = state.user?.role || "MEMBER";
    $("#profile-name").textContent = name;
    $("#profile-role").textContent = role;
    $("#profile-avatar").textContent = name.trim().charAt(0).toUpperCase();
    $("#topbar-avatar").textContent = name.trim().charAt(0).toUpperCase();
    buildNavigation();
  }

  function buildNavigation() {
    const role = state.user?.role;
    const items = NAVIGATION[role] || [];
    $("#side-nav").innerHTML = items.map(item =>
      '<button type="button" class="nav-link ' + (item.id === state.view ? "active" : "") +
      '" data-view="' + item.id + '"><span class="nav-icon">' + item.icon +
      '</span><span>' + item.label + '</span>' +
      (item.id === "create" ? '<span class="nav-plus">+</span>' : "") + "</button>"
    ).join("");
  }

  function setPageHeading(view) {
    const title = TITLES[view] || "Workspace";
    $("#page-title").textContent = title;
    $("#breadcrumb-current").textContent = title.toUpperCase();
    buildNavigation();
  }

  function setLoading() {
    viewContent.innerHTML = '<div class="loading-state"><span class="spinner"></span><span>Loading your workspace…</span></div>';
  }

  function errorPanel(error) {
    viewContent.innerHTML = '<section class="empty-state error-state"><span class="empty-icon">!</span>' +
      '<h3>That did not load</h3><p>' + escapeHtml(error.message) +
      '</p><button class="button button-secondary" type="button" data-action="refresh">Try again</button></section>';
  }

  async function navigate(view) {
    const allowed = (NAVIGATION[state.user?.role] || []).some(item => item.id === view);
    if (!allowed) return;
    state.view = view;
    setPageHeading(view);
    setLoading();
    try {
      if (state.user.role === "DONOR") await renderDonorView(view);
      else if (state.user.role === "RECEIVER") await renderReceiverView(view);
      else if (state.user.role === "ADMIN") await renderAdminView(view);
    } catch (error) {
      errorPanel(error);
    }
  }

  function metricCard(label, value, note, icon) {
    const displayValue = typeof value === "number" ? formatNumber(value) : escapeHtml(value);
    return '<article class="metric-card"><div class="metric-top"><span>' + escapeHtml(label) +
      '</span><span class="metric-icon">' + icon + '</span></div><strong class="metric-value">' +
      displayValue + '</strong><span class="metric-note">' + escapeHtml(note) + "</span></article>";
  }

  function emptyState(title, message, action = "") {
    return '<section class="empty-state"><span class="empty-icon">✳</span><h3>' +
      escapeHtml(title) + '</h3><p>' + escapeHtml(message) + "</p>" + action + "</section>";
  }

  function donationCard(donation, options = {}) {
    const status = String(donation.status || "").toUpperCase();
    const canReview = options.canReview && status === "REQUESTED";
    const canRequest = options.canRequest && !options.alreadyRequested &&
      (status === "AVAILABLE" || status === "REQUESTED");
    return '<article class="donation-card">' +
      '<div class="donation-card-head"><span class="food-category">' +
      escapeHtml(donation.foodCategory || "FOOD") + '</span>' + statusPill(status) + '</div>' +
      '<h3>' + escapeHtml(donation.foodName) + '</h3>' +
      '<div class="donation-meta"><span>◉ ' + escapeHtml(donation.location) + '</span>' +
      '<span>▣ Quantity: ' + escapeHtml(donation.quantity) + '</span></div>' +
      '<div class="donation-deadline"><span>Safe collection by</span><strong>' +
      formatDate(donation.expiryTime) + '</strong></div>' +
      '<div class="donation-card-footer"><span class="muted">Donation #' +
      escapeHtml(donation.donationId) + '</span>' +
      (canReview ? '<button class="button button-secondary button-small" data-action="review-donation" data-id="' +
        escapeHtml(donation.donationId) + '">Review requests</button>' : "") +
      (canRequest ? '<button class="button button-primary button-small" data-action="request-donation" data-id="' +
        escapeHtml(donation.donationId) + '">Request food <span aria-hidden="true">→</span></button>' : "") +
      (options.alreadyRequested ? '<span class="already-requested">Request sent</span>' : "") +
      "</div></article>";
  }

  function table(headers, rows, emptyMessage = "Nothing to show yet.") {
    if (!rows.length) return emptyState("No records yet", emptyMessage);
    return '<div class="table-wrap"><table><thead><tr>' +
      headers.map(header => "<th>" + header + "</th>").join("") +
      "</tr></thead><tbody>" + rows.join("") + "</tbody></table></div>";
  }

  async function renderDonorView(view) {
    if (view === "overview") {
      const donations = await api("/api/donor/donations");
      const count = status => donations.filter(item => item.status === status).length;
      const recent = donations.slice(0, 4);
      viewContent.innerHTML =
        '<div class="welcome-row"><div><span class="eyebrow">YOUR IMPACT</span><h2>Hello, ' +
        escapeHtml(state.user.name.split(" ")[0]) + '.</h2><p>Here is what is happening with your food donations.</p></div>' +
        '<button class="button button-primary" data-view="create">＋ Share food</button></div>' +
        '<div class="metric-grid">' +
        metricCard("Total donations", donations.length, "All food shared", "▤") +
        metricCard("Available", count("AVAILABLE"), "Open for requests", "◷") +
        metricCard("Awaiting requests", count("REQUESTED"), "Need your review", "↗") +
        metricCard("Completed", count("COMPLETED"), "Successfully matched", "✓") +
        "</div><div class=\"section-heading\"><div><span class=\"eyebrow\">LATEST ACTIVITY</span><h2>Recent donations</h2></div>" +
        '<button class="text-button" data-view="donations">View all →</button></div>' +
        (recent.length ? '<div class="donation-grid">' + recent.map(item => donationCard(item, { canReview: true })).join("") +
          "</div>" : emptyState("Your first donation starts here", "Share surplus food with someone who can use it.", '<button class="button button-primary" data-view="create">Create donation</button>'));
      return;
    }

    if (view === "create") {
      const now = new Date();
      const later = new Date(now.getTime() + 3 * 60 * 60 * 1000);
      viewContent.innerHTML =
        '<div class="form-layout"><section class="panel form-panel"><div class="panel-heading"><span class="eyebrow">SHARE SURPLUS FOOD</span>' +
        '<h2>List a donation</h2><p>Add accurate details so receivers can arrange a safe pickup.</p></div>' +
        '<form id="donation-form" class="form-stack">' +
        '<label>Food name<input name="foodName" type="text" minlength="2" maxlength="150" placeholder="e.g. Vegetable pulao" required></label>' +
        '<div class="form-grid"><label>Food category<select name="foodCategory" required><option value="Veg">Veg</option><option value="Non-veg">Non-veg</option></select></label>' +
        '<label>Quantity<input name="quantity" type="number" min="0.01" max="99999999.99" step="0.01" placeholder="e.g. 12" required></label></div>' +
        '<label>Pickup location<input name="location" type="text" minlength="2" maxlength="255" placeholder="Area, landmark, city" required></label>' +
        '<div class="form-grid"><label>Prepared date & time<input name="preparedTime" type="datetime-local" required value="' + toLocalInput(now) + '"></label>' +
        '<label>Safe collection deadline<input name="expiryTime" type="datetime-local" required value="' + toLocalInput(later) + '"></label></div>' +
        '<div class="form-hint">Only list food that is safe to consume. The collection deadline must be in the future.</div>' +
        '<button class="button button-primary" type="submit">Publish donation <span aria-hidden="true">→</span></button></form></section>' +
        '<aside class="side-note"><span class="note-icon">✳</span><h3>A good listing helps food find a home.</h3>' +
        '<p>Use a clear food name, realistic quantity and a pickup location receivers can find. Always set an honest collection deadline.</p></aside></div>';
      return;
    }

    if (view === "donations" || view === "history") {
      const path = view === "history" ? "/api/donor/history" : "/api/donor/donations";
      const donations = await api(path);
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">' +
        (view === "history" ? "PAST CONTRIBUTIONS" : "YOUR LISTINGS") + '</span><h2>' +
        (view === "history" ? "Completed and expired donations" : "Every donation, in one place") +
        '</h2><p class="section-description">' + (view === "history" ? "A record of food that reached its deadline or was successfully matched." : "Review the status of your listings and respond to receiver requests.") +
        '</p></div>' + (view === "donations" ? '<button class="button button-primary" data-view="create">＋ New donation</button>' : "") + "</div>" +
        (donations.length ? '<div class="donation-grid">' + donations.map(item => donationCard(item, { canReview: view === "donations" })).join("") +
          "</div>" : emptyState(view === "history" ? "No donation history yet" : "No donations listed", view === "history" ? "Completed or expired donations will appear here." : "Create your first listing to share surplus food.", view === "donations" ? '<button class="button button-primary" data-view="create">Create donation</button>' : ""));
      return;
    }
  }

  function toLocalInput(date) {
    const pad = value => String(value).padStart(2, "0");
    return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate()) +
      "T" + pad(date.getHours()) + ":" + pad(date.getMinutes());
  }

  async function openDonationRequests(donationId) {
    state.modalDonationId = donationId;
    modalRoot.innerHTML = '<div class="modal-backdrop" data-action="close-modal"><section class="modal-card" role="dialog" aria-modal="true" aria-labelledby="modal-title">' +
      '<div class="loading-state"><span class="spinner"></span><span>Loading requests…</span></div></section></div>';
    try {
      const requests = await api("/api/donor/donations/" + encodeURIComponent(donationId) + "/requests");
      modalRoot.innerHTML = '<div class="modal-backdrop" data-action="close-modal"><section class="modal-card" role="dialog" aria-modal="true" aria-labelledby="modal-title">' +
        '<div class="modal-header"><div><span class="eyebrow">DONATION #' + escapeHtml(donationId) +
        '</span><h2 id="modal-title">Receiver requests</h2></div><button class="icon-button" data-action="close-modal" aria-label="Close">×</button></div>' +
        (requests.length ? '<div class="request-list">' + requests.map(request =>
          '<article class="request-row"><div><strong>Request #' + escapeHtml(request.requestId) +
          '</strong><span>Receiver account #' + escapeHtml(request.receiverId) + '</span><small>' +
          formatDate(request.requestDate) + '</small></div><div class="request-actions">' +
          statusPill(request.status) +
          (request.status === "PENDING" ? '<button class="button button-primary button-small" data-action="accept-request" data-id="' +
            escapeHtml(request.requestId) + '">Accept</button><button class="button button-quiet button-small" data-action="reject-request" data-id="' +
            escapeHtml(request.requestId) + '">Reject</button>' : "") +
          "</div></article>").join("") + "</div>" : emptyState("No requests yet", "Receiver requests for this donation will appear here.")) +
        "</section></div>";
    } catch (error) {
      modalRoot.innerHTML = '<div class="modal-backdrop" data-action="close-modal"><section class="modal-card">' +
        '<button class="icon-button modal-close" data-action="close-modal">×</button><h2>Could not load requests</h2><p>' +
        escapeHtml(error.message) + "</p></section></div>";
    }
  }

  async function renderReceiverView(view) {
    if (view === "overview") {
      const [donations, requests] = await Promise.all([
        api("/api/receiver/donations"), api("/api/receiver/requests")
      ]);
      const pending = requests.filter(item => item.status === "PENDING").length;
      const requestedDonations = new Set(requests.map(item => Number(item.donationId)));
      const suggestions = donations.filter(item => !requestedDonations.has(Number(item.donationId))).slice(0, 3);
      viewContent.innerHTML =
        '<div class="welcome-row"><div><span class="eyebrow">YOUR COMMUNITY</span><h2>Find good food, ' +
        escapeHtml(state.user.name.split(" ")[0]) + '.</h2><p>Discover nearby donations and keep track of your pickup requests.</p></div>' +
        '<button class="button button-primary" data-view="browse">Explore food <span aria-hidden="true">→</span></button></div>' +
        '<div class="metric-grid">' +
        metricCard("Food listings", donations.length, "Currently open for requests", "⌕") +
        metricCard("My requests", requests.length, "Requests you have sent", "▤") +
        metricCard("Awaiting decision", pending, "Pending with donors", "◷") +
        metricCard("Accepted", requests.filter(item => item.status === "ACCEPTED").length, "Ready to coordinate pickup", "✓") +
        "</div><div class=\"section-heading\"><div><span class=\"eyebrow\">FRESH LISTINGS</span><h2>Food you can request</h2></div>" +
        '<button class="text-button" data-view="browse">Browse all →</button></div>' +
        (suggestions.length ? '<div class="donation-grid">' + suggestions.map(item => donationCard(item, { canRequest: true })).join("") +
          "</div>" : emptyState("No new listings right now", "Check again later or search by pickup location."));
      return;
    }

    if (view === "browse") {
      const query = state.searchLocation.trim();
      const endpoint = query ? "/api/receiver/donations/search?location=" + encodeURIComponent(query) : "/api/receiver/donations";
      const [donations, requests] = await Promise.all([
        api(endpoint), api("/api/receiver/requests")
      ]);
      const requestedIds = new Set(requests.map(item => Number(item.donationId)));
      viewContent.innerHTML =
        '<div class="section-heading"><div><span class="eyebrow">OPEN FOOD DONATIONS</span><h2>Find food near you</h2><p class="section-description">Browse unexpired food listings available for pickup. A listing can receive more than one request before the donor decides.</p></div></div>' +
        '<form id="search-form" class="search-bar"><span>⌕</span><input name="location" type="search" value="' + escapeHtml(query) +
        '" maxlength="255" placeholder="Search by area or pickup location"><button class="button button-primary" type="submit">Search</button>' +
        (query ? '<button class="button button-quiet" type="button" data-action="clear-search">Clear</button>' : "") + "</form>" +
        '<div class="results-caption">' + formatNumber(donations.length) + " listing(s) found" +
        (query ? ' for <strong>' + escapeHtml(query) + "</strong>" : "") + "</div>" +
        (donations.length ? '<div class="donation-grid">' + donations.map(item => donationCard(item, {
          canRequest: !requestedIds.has(Number(item.donationId)),
          alreadyRequested: requestedIds.has(Number(item.donationId))
        })).join("") + "</div>" : emptyState("No matching food found", "Try another location or clear the search."));
      return;
    }

    if (view === "requests") {
      const requests = await api("/api/receiver/requests");
      const rows = requests.map(item => '<tr><td><strong>#' + escapeHtml(item.requestId) +
        '</strong></td><td>#' + escapeHtml(item.donationId) + '</td><td>' + formatDate(item.requestDate) +
        '</td><td>' + statusPill(item.status) + '</td><td><button class="button button-quiet button-small" data-action="view-request" data-id="' +
        escapeHtml(item.requestId) + '">Details</button></td></tr>');
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">YOUR ACTIVITY</span><h2>Requests you have made</h2><p class="section-description">Track each request. Once a donor accepts, coordinate the collection directly with them.</p></div>' +
        '<button class="button button-primary" data-view="browse">Find food</button></div>' +
        table(["REQUEST", "DONATION", "SUBMITTED", "STATUS", ""], rows, "Your food requests will appear here.");
      return;
    }
  }

  async function openReceiverRequest(requestId) {
    const request = await api("/api/receiver/requests/" + encodeURIComponent(requestId));
    modalRoot.innerHTML = '<div class="modal-backdrop" data-action="close-modal"><section class="modal-card" role="dialog" aria-modal="true">' +
      '<div class="modal-header"><div><span class="eyebrow">REQUEST DETAILS</span><h2>Request #' +
      escapeHtml(request.requestId) + "</h2></div><button class=\"icon-button\" data-action=\"close-modal\">×</button></div>" +
      '<div class="detail-list"><div><span>Donation ID</span><strong>#' + escapeHtml(request.donationId) +
      '</strong></div><div><span>Submitted</span><strong>' + formatDate(request.requestDate) +
      '</strong></div><div><span>Current status</span><strong>' + statusPill(request.status) +
      "</strong></div></div><p class=\"modal-note\">Request status is updated by the donor. This view only shows information returned by your account's request endpoint.</p></section></div>";
  }

  async function renderFeedback() {
    const feedback = await api("/api/feedback/mine");
    viewContent.innerHTML =
      '<div class="form-layout"><section class="panel form-panel"><div class="panel-heading"><span class="eyebrow">HELP US IMPROVE</span><h2>Share your experience</h2><p>Your feedback helps make food sharing safer and easier for everyone.</p></div>' +
      '<form id="feedback-form" class="form-stack"><label>Your rating<select name="rating" required><option value="5">5 — Excellent</option><option value="4">4 — Good</option><option value="3">3 — Okay</option><option value="2">2 — Needs work</option><option value="1">1 — Poor</option></select></label>' +
      '<label>Your message<textarea name="message" rows="5" maxlength="2000" placeholder="Tell us what worked well or what we can improve…" required></textarea></label>' +
      '<button class="button button-primary" type="submit">Send feedback <span aria-hidden="true">→</span></button></form></section>' +
      '<aside class="side-note"><span class="note-icon">✳</span><h3>Your voice matters.</h3><p>Feedback is tied to your signed-in account. Only you can view your own feedback history.</p></aside></div>' +
      '<div class="section-heading feedback-history-heading"><div><span class="eyebrow">YOUR SUBMISSIONS</span><h2>Feedback history</h2></div></div>' +
      (feedback.length ? '<div class="feedback-list">' + feedback.map(item =>
        '<article class="feedback-item"><div class="feedback-rating">' + "★".repeat(Number(item.rating)) +
        '<span>' + item.rating + '/5</span></div><p>' + escapeHtml(item.message) +
        '</p><small>Feedback #' + escapeHtml(item.feedbackId) + "</small></article>").join("") +
        "</div>" : emptyState("No feedback submitted", "Your feedback submissions will be listed here."));
  }

  async function renderAdminView(view) {
    if (view === "overview") {
      const data = await api("/api/admin/dashboard");
      viewContent.innerHTML =
        '<div class="welcome-row"><div><span class="eyebrow">PLATFORM SNAPSHOT</span><h2>Community at a glance.</h2><p>Monitor users, donations and requests across SharePlate.</p></div></div>' +
        '<div class="section-heading compact-heading"><div><span class="eyebrow">COMMUNITY</span><h2>Accounts</h2></div></div>' +
        '<div class="metric-grid">' +
        metricCard("Total users", data.totalUsers, data.blockedUsers + " blocked accounts", "♙") +
        metricCard("Donors", data.donors, "Food contributors", "＋") +
        metricCard("Receivers", data.receivers, "Community organisations", "⌂") +
        metricCard("Administrators", data.admins, "Platform operators", "◇") +
        "</div><div class=\"section-heading compact-heading\"><div><span class=\"eyebrow\">FOOD OPERATIONS</span><h2>Donations</h2></div></div>" +
        '<div class="metric-grid">' +
        metricCard("Total donations", data.totalDonations, "All-time listings", "▤") +
        metricCard("Available", data.availableDonations, "Open for requests", "◷") +
        metricCard("Requested", data.requestedDonations, "Awaiting donor decisions", "↗") +
        metricCard("Completed", data.completedDonations, data.expiredDonations + " expired", "✓") +
        "</div><div class=\"section-heading compact-heading\"><div><span class=\"eyebrow\">REQUESTS & FEEDBACK</span><h2>Engagement</h2></div></div>" +
        '<div class="metric-grid">' +
        metricCard("Total requests", data.totalRequests, data.pendingRequests + " pending", "▤") +
        metricCard("Accepted", data.acceptedRequests, "Successful matches", "✓") +
        metricCard("Rejected", data.rejectedRequests, "Closed requests", "−") +
        metricCard("Average rating", Number(data.averageFeedbackRating || 0).toFixed(1) + "/5", data.totalFeedback + " feedback entries", "★") +
        "</div>";
      return;
    }

    if (view === "users") {
      const query = state.roleFilter ? "?role=" + encodeURIComponent(state.roleFilter) : "";
      const users = await api("/api/admin/users" + query);
      const rows = users.map(user => {
        const canModerate = user.role !== "ADMIN" && Number(user.userId) !== Number(state.user.userId);
        return '<tr><td><strong>' + escapeHtml(user.name) + '</strong><small class="table-subline">#' +
          escapeHtml(user.userId) + '</small></td><td>' + escapeHtml(user.email) +
          '</td><td>' + escapeHtml(user.phone) + '</td><td>' + escapeHtml(user.role) +
          '</td><td>' + (user.blocked ? '<span class="status status-rejected">BLOCKED</span>' : '<span class="status status-available">ACTIVE</span>') +
          '</td><td>' + (canModerate ? '<button class="button button-small ' +
            (user.blocked ? "button-secondary" : "button-quiet") + '" data-action="' +
            (user.blocked ? "unblock-user" : "block-user") + '" data-id="' + escapeHtml(user.userId) + '">' +
            (user.blocked ? "Unblock" : "Block") + "</button>" : '<span class="muted">Protected</span>') + "</td></tr>";
      });
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">ACCOUNT DIRECTORY</span><h2>Manage community accounts</h2><p class="section-description">Review account roles and moderate donor or receiver access.</p></div></div>' +
        '<div class="filter-row"><label class="filter-label" for="role-filter">Filter by role</label><select id="role-filter"><option value="" ' +
        (!state.roleFilter ? "selected" : "") + '>All roles</option><option value="DONOR" ' +
        (state.roleFilter === "DONOR" ? "selected" : "") + '>Donors</option><option value="RECEIVER" ' +
        (state.roleFilter === "RECEIVER" ? "selected" : "") + '>Receivers</option><option value="ADMIN" ' +
        (state.roleFilter === "ADMIN" ? "selected" : "") + '>Admins</option></select><span class="results-caption">' +
        formatNumber(users.length) + " account(s)</span></div>" +
        table(["ACCOUNT", "EMAIL", "PHONE", "ROLE", "ACCESS", "ACTION"], rows, "No accounts match this filter.");
      return;
    }

    if (view === "donations") {
      const donations = await api("/api/admin/donations");
      const rows = donations.map(item => '<tr><td><strong>#' + escapeHtml(item.donationId) +
        '</strong></td><td>' + escapeHtml(item.foodName) + '<small class="table-subline">' +
        escapeHtml(item.foodCategory) + '</small></td><td>' + escapeHtml(item.donorId) +
        '</td><td>' + escapeHtml(item.quantity) + '</td><td>' + escapeHtml(item.location) +
        '</td><td>' + formatDate(item.expiryTime) + '</td><td>' + statusPill(item.status) + "</td></tr>");
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">FOOD INVENTORY</span><h2>All donations</h2><p class="section-description">Every food listing currently recorded by the platform.</p></div></div>' +
        table(["ID", "FOOD", "DONOR", "QUANTITY", "LOCATION", "DEADLINE", "STATUS"], rows, "No donations have been created.");
      return;
    }

    if (view === "requests") {
      const requests = await api("/api/admin/requests");
      const rows = requests.map(item => '<tr><td><strong>#' + escapeHtml(item.requestId) +
        '</strong></td><td>#' + escapeHtml(item.donationId) + '</td><td>#' +
        escapeHtml(item.receiverId) + '</td><td>' + formatDate(item.requestDate) +
        '</td><td>' + statusPill(item.status) + "</td></tr>");
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">MATCHING ACTIVITY</span><h2>All receiver requests</h2><p class="section-description">Monitor request outcomes across all donations.</p></div></div>' +
        table(["REQUEST", "DONATION", "RECEIVER", "SUBMITTED", "STATUS"], rows, "No receiver requests have been submitted.");
      return;
    }

    if (view === "feedback") {
      const feedback = await api("/api/admin/feedback");
      const rows = feedback.map(item => '<tr><td>#' + escapeHtml(item.feedbackId) +
        '</td><td>#' + escapeHtml(item.userId) + '</td><td><span class="rating-stars">' +
        "★".repeat(Number(item.rating)) + '</span> ' + item.rating + "/5</td><td class=\"message-cell\">" +
        escapeHtml(item.message) + "</td></tr>");
      viewContent.innerHTML = '<div class="section-heading"><div><span class="eyebrow">COMMUNITY VOICE</span><h2>Submitted feedback</h2><p class="section-description">Review feedback from donors and receivers.</p></div></div>' +
        table(["FEEDBACK", "USER", "RATING", "MESSAGE"], rows, "No feedback has been submitted.");
    }
  }

  async function refreshCurrentView() {
    await navigate(state.view);
  }

  async function handleAction(action, id) {
    if (action === "refresh") return refreshCurrentView();
    if (action === "close-modal") {
      modalRoot.innerHTML = "";
      return;
    }
    if (action === "review-donation") return openDonationRequests(id);
    if (action === "request-donation") {
      try {
        await api("/api/receiver/requests", { method: "POST", body: JSON.stringify({ donationId: Number(id) }) });
        toast("Your request has been sent to the donor.");
        return navigate("requests");
      } catch (error) { toast(error.message, "error"); return; }
    }
    if (action === "accept-request" || action === "reject-request") {
      const verb = action === "accept-request" ? "accept" : "reject";
      try {
        await api("/api/donor/requests/" + encodeURIComponent(id) + "/" + verb, { method: "POST" });
        toast(verb === "accept" ? "Request accepted. Other pending requests were closed." : "Request rejected.");
        await openDonationRequests(state.modalDonationId);
        await refreshCurrentView();
      } catch (error) { toast(error.message, "error"); }
      return;
    }
    if (action === "view-request") {
      try { await openReceiverRequest(id); }
      catch (error) { toast(error.message, "error"); }
      return;
    }
    if (action === "block-user" || action === "unblock-user") {
      const verb = action === "block-user" ? "block" : "unblock";
      const confirmed = window.confirm("Are you sure you want to " + verb + " this account?");
      if (!confirmed) return;
      try {
        const result = await api("/api/admin/users/" + encodeURIComponent(id) + "/" + verb, { method: "POST" });
        toast(result.message || "Account updated.");
        await refreshCurrentView();
      } catch (error) { toast(error.message, "error"); }
      return;
    }
    if (action === "clear-search") {
      state.searchLocation = "";
      return navigate("browse");
    }
  }

  async function submitLogin(form) {
    const values = Object.fromEntries(new FormData(form).entries());
    try {
      const response = await api("/api/auth/login", { method: "POST", body: JSON.stringify(values) });
      establishSession(response);
      toast("Welcome back, " + response.user.name.split(" ")[0] + ".");
    } catch (error) {
      toast(error.message, "error");
    }
  }

  async function submitRegistration(form) {
    const values = Object.fromEntries(new FormData(form).entries());
    values.role = String(values.role || "").toUpperCase();
    try {
      const response = await api("/api/auth/register", { method: "POST", body: JSON.stringify(values) });
      establishSession(response);
      toast("Your SharePlate account is ready.");
    } catch (error) {
      toast(error.message, "error");
    }
  }

  function establishSession(response) {
    if (!response?.accessToken || !response?.user) {
      throw new Error("The server returned an incomplete sign-in response.");
    }
    state.token = response.accessToken;
    state.user = response.user;
    state.view = "overview";
    sessionStorage.setItem(TOKEN_KEY, state.token);
    showWorkspace();
    navigate("overview");
  }

  async function submitDonation(form) {
    const values = Object.fromEntries(new FormData(form).entries());
    values.quantity = Number(values.quantity);
    try {
      values.preparedTime = localInputToUtc(values.preparedTime);
      values.expiryTime = localInputToUtc(values.expiryTime);
      await api("/api/donor/donations", { method: "POST", body: JSON.stringify(values) });
      toast("Donation published successfully.");
      navigate("donations");
    } catch (error) { toast(error.message, "error"); }
  }

  function localInputToUtc(value) {
    // datetime-local is expressed in the visitor's timezone; the API stores UTC LocalDateTime.
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) throw new Error("Enter a valid preparation and collection time.");
    return date.toISOString().slice(0, 19);
  }

  async function submitSearch(form) {
    const values = new FormData(form);
    state.searchLocation = String(values.get("location") || "").trim();
    navigate("browse");
  }

  async function submitFeedback(form) {
    const values = Object.fromEntries(new FormData(form).entries());
    values.rating = Number(values.rating);
    try {
      await api("/api/feedback", { method: "POST", body: JSON.stringify(values) });
      toast("Thanks for sharing your feedback.");
      navigate("feedback");
    } catch (error) { toast(error.message, "error"); }
  }

  async function signOut() {
    try {
      if (state.token) await api("/api/auth/logout", { method: "POST" });
    } catch (error) {
      // The local session is still cleared if the server is unavailable.
    }
    clearSession();
    modalRoot.innerHTML = "";
    showAuth("login");
    toast("You have signed out.");
  }

  document.addEventListener("click", async event => {
    const navButton = event.target.closest("[data-view]");
    if (navButton) {
      event.preventDefault();
      await navigate(navButton.dataset.view);
      return;
    }
    const authButton = event.target.closest("[data-auth-mode]");
    if (authButton) {
      showAuth(authButton.dataset.authMode);
      return;
    }
    const actionButton = event.target.closest("[data-action]");
    if (actionButton) {
      if (actionButton.dataset.action === "close-modal"
          && actionButton.classList.contains("modal-backdrop")
          && event.target !== actionButton) return;
      await handleAction(actionButton.dataset.action, actionButton.dataset.id);
    }
  });

  document.addEventListener("submit", async event => {
    const form = event.target;
    if (!form.id) return;
    event.preventDefault();
    if (form.id === "login-form") await submitLogin(form);
    if (form.id === "register-form") await submitRegistration(form);
    if (form.id === "donation-form") await submitDonation(form);
    if (form.id === "search-form") await submitSearch(form);
    if (form.id === "feedback-form") await submitFeedback(form);
  });

  document.addEventListener("change", async event => {
    if (event.target.id === "role-filter") {
      state.roleFilter = event.target.value;
      await navigate("users");
    }
  });

  $("#signout-button").addEventListener("click", signOut);
  $("#current-year").textContent = new Date().getFullYear();

  async function init() {
    if (!state.token) {
      showAuth("login");
      return;
    }
    try {
      state.user = await api("/api/auth/me");
      showWorkspace();
      await navigate("overview");
    } catch (error) {
      if (!state.token) return;
      toast(error.message, "error");
      showAuth("login");
    }
  }

  init();
})();
