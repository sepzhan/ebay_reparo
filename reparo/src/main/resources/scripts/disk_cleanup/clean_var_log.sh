#!/bin/bash
# clean /var/log/
size=`ls -s /var/log/nova/nova-compute.log | awk '{ print $1 }'`
limit=$((10 * 1024 * 1024))
if [[ $size -ge $limit ]];then
    cat /dev/null > /var/log/nova/nova-compute.log
fi

rm -f /var/log/*/*.log.*.gz

echo "All cleaned up"