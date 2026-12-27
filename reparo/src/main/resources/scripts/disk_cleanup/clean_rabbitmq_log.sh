#!/bin/bash
# clean  rabbitmq log
rm -rf /var/log/rabbitmq/*.log
rm -rf /var/log/rabbitmq/*.log.[1-9]{1,}

echo "All cleaned up"