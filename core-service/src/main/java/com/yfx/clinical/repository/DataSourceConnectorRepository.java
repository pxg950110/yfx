package com.yfx.clinical.repository;

import com.yfx.clinical.entity.DataSourceConnector;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 临床数据源连接器数据访问仓库。
 */
public interface DataSourceConnectorRepository extends JpaRepository<DataSourceConnector, Long> {

    /**
     * 根据连接器名称查询连接器配置。
     *
     * @param name 连接器名称
     * @return 连接器 Optional 包装
     */
    Optional<DataSourceConnector> findByName(String name);

    /**
     * 查询所有已启用的连接器配置列表。
     *
     * @return 启用的连接器列表
     */
    List<DataSourceConnector> findByEnabledTrue();
}
