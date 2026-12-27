#!/bin/bash
# clean httpd log
rm -f /var/log/httpd/foreman-ssl_access_ssl.log-*
rm -f /var/log/httpd/puppet_access_ssl.log-*

echo "All cleaned up"
