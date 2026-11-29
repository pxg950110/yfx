package com.yfx.clinical.repository;

import com.yfx.clinical.entity.DataIngestionBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 数据接入批次台账数据访问仓库。
 */
public interface DataIngestionBatchRepository extends JpaRepository<DataIngestionBatch, Long> {

    /**
     * 根据批次流水号查询批次记录。
     *
     * @param batchNo 批次流水号
     * @return 批次记录 Optional 包装
     */
    Optional<DataIngestionBatch> findByBatchNo(String batchNo);

    /**
     * 根据连接器 ID 查询接入批次列表，按创建时间倒序排列。
     *
     * @param connectorId 连接器 ID
     * @return 批次列表
     */
    List<DataIngestionBatch> findByConnectorIdOrderByCreatedAtDesc(Long connectorId);
}
