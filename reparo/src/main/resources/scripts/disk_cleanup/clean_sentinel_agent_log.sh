#!/bin/bash
# clean  sentinel agent log
rm -rf /data/log/sentinel-agent/*.unknownuser.log.ERROR.*
rm -rf /data/log/sentinel-agent/*.unknownuser.log.INFO.*

echo "All cleaned up"