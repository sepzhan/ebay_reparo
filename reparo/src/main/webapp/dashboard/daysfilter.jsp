<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%
    // Get parameters for customization
    String baseUrl = request.getParameter("baseUrl");
    String redirectUrl = request.getParameter("redirectUrl");
    String containerId = request.getParameter("containerId");

    // Set defaults if not provided
    if (baseUrl == null) baseUrl = "";
    if (redirectUrl == null) redirectUrl = request.getRequestURI();
    if (containerId == null) containerId = "daysFilterDefault";
%>

<div class="days-filter-container" id="<%=containerId%>">
    <label for="daysSelect">Days filter:</label>
    <select id="daysSelect" name="days" class="days-filter-select">
        <option value="">All time</option>
        <option value="7">Last 7 days</option>
        <option value="14">Last 14 days</option>
        <option value="30">Last 30 days</option>
        <option value="60">Last 60 days</option>
        <option value="90">Last 90 days</option>
        <option value="180">Last 180 days</option>
        <option value="360">Last 360 days</option>
    </select>
</div>

<script>
(function() {
    // Use closure to avoid global variable conflicts
    const containerId = '<%=containerId%>';
    const baseUrl = '<%=baseUrl%>';
    const redirectUrl = '<%=redirectUrl%>';

    document.addEventListener('DOMContentLoaded', function() {
        const container = document.getElementById(containerId);
        const daysSelect = container.querySelector('#daysSelect');

        // Function to get URL parameter value
        function getUrlParameter(name) {
            const urlParams = new URLSearchParams(window.location.search);
            return urlParams.get(name);
        }

        // Function to build URL with all current parameters
        function buildUrlWithDays(days) {
            const currentUrl = new URL(window.location);
            const params = new URLSearchParams(currentUrl.search);

            if (days && days !== '') {
                params.set('days', days);
            } else {
                params.delete('days');
            }

            const targetUrl = baseUrl || currentUrl.pathname;
            return targetUrl + (params.toString() ? '?' + params.toString() : '');
        }

        // Initialize select with URL parameter value if present
        const daysFromUrl = getUrlParameter('days');
        if (daysFromUrl) {
            daysSelect.value = daysFromUrl;
        }

        // Handle dropdown change - trigger immediately
        daysSelect.addEventListener('change', function() {
            const selectedValue = daysSelect.value;
            const newUrl = buildUrlWithDays(selectedValue);
            window.location.href = newUrl;
        });

        // Make the filter function available globally for integration with other filters
        window.DaysFilter = window.DaysFilter || {};
        window.DaysFilter[containerId] = {
            getDays: function() {
                return daysSelect.value;
            },
            setDays: function(value) {
                daysSelect.value = value;
            },
            buildUrlWithDays: buildUrlWithDays
        };
    });
})();
</script>

<style>
.days-filter-container {
    margin: 10px 0;
    padding: 10px;
    border-radius: 4px;
    display: flex;
    flex-direction: row;
    flex-wrap: nowrap;
    justify-content: flex-end;
    align-items: center;
}

.days-filter-container label {
    margin-right: 10px;
    font-weight: bold;
    display: inline-block;
    margin-bottom: 0px;
}

.days-filter-select {
    padding: 5px 8px;
    border: 1px solid #ccc;
    border-radius: 3px;
    background-color: white;
    font-size: 14px;
    min-width: 120px;
    margin-bottom: 0px;
}

.days-filter-select:focus {
    outline: none;
    border-color: #007bff;
    box-shadow: 0 0 0 2px rgba(0,123,255,0.25);
}
</style>
