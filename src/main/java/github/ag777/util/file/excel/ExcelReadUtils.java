package github.ag777.util.file.excel;

import github.ag777.util.file.FileUtils;
import github.ag777.util.lang.IOUtils;
import github.ag777.util.lang.exception.Assert;
import org.apache.commons.io.input.CloseShieldInputStream;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellReference;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 基于 Apache POI 的 Excel 读取工具，支持读取 XLS 和 XLSX。
 * 数据读取方法一次性加载工作簿，返回与工作簿独立的字符串集合。
 * <p>
 * 读取方法中的 skipRows 表示从每个 Sheet 开头跳过的行数，按行下标计算；
 * 例如 skipRows 为 2 时跳过行下标 0 和 1，即使这些行是空行或未定义行。
 * </p>
 *
 * <pre>{@code
 * // 从指定 Sheet 读取数据，按 a/b/c/.../aa 为键，跳过前 2 行
 * List<Map<String, String>> rows = ExcelReadUtils.readSheet("demo.xlsx", "明细", 2);
 * // 用第 2 行的显示文本作为键，读取其下方的数据，行号从 0 开始
 * List<Map<String, String>> data = ExcelReadUtils.readByHeader("demo.xlsx", 0, 1);
 * }</pre>
 *
 * @see <a href="https://poi.apache.org/apidocs/org/apache/poi/ss/usermodel/">Apache POI 官方文档</a>
 * @author ag777
 */
public class ExcelReadUtils {

	/** 移除指定下标的 Sheet，不负责保存或关闭工作簿。 */
	public static void removeSheet(Workbook wb, int index) throws IllegalArgumentException {
		wb.removeSheetAt(index);
	}

	/** 按工作簿中的顺序获取 Sheet 名称，不关闭工作簿。 */
	public static List<String> getSheetNameList(Workbook wb) {
		List<String> names = new ArrayList<>(wb.getNumberOfSheets());
		for (Sheet sheet : wb) {
			names.add(sheet.getSheetName());
		}
		return names;
	}

	/** 加载可编辑的工作簿，不持有源文件句柄。调用方负责关闭返回的工作簿。 */
	public static Workbook getWorkBook(String filePath) throws IllegalArgumentException, EncryptedDocumentException, IOException, InvalidFormatException {
		Assert.notBlank(filePath, "文件路径不能为空");
		return getWorkBook(FileUtils.getInputStream(filePath));
	}

	/**
	 * 加载可编辑的工作簿。无论加载是否成功，本方法都会关闭传入流；
	 * 调用方负责关闭返回的工作簿。
	 */
	public static Workbook getWorkBook(InputStream inputStream) throws IllegalArgumentException, EncryptedDocumentException, IOException, InvalidFormatException {
		Assert.notNull(inputStream, "文件流不能为空");
		try {
			return openFromStream(inputStream);
		} finally {
			IOUtils.close(inputStream);
		}
	}

	/**
	 * 读取 Excel 文件中的所有 Sheet，并以 Sheet 名称为键返回。
	 * 行映射使用小写 Excel 列名（a、b、…、aa）作为键，保留已定义的空行，不补未定义的行或列。
	 *
	 * @param filePath Excel 文件路径
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return Sheet 名称与行数据的映射，按工作簿中的 Sheet 顺序排列
	 * @throws IllegalArgumentException 文件路径为空或 skipRows 小于 0
	 * @throws EncryptedDocumentException 工作簿加密或解密失败
	 * @throws InvalidFormatException 工作簿格式不正确
	 * @throws IOException 文件读取失败
	 */
	public static Map<String, List<Map<String, String>>> readSheetMap(String filePath, int skipRows) throws IllegalArgumentException, EncryptedDocumentException, InvalidFormatException, IOException {
		validateSkipRows(skipRows);
		try (Workbook workbook = openReadOnly(filePath)) {
			return readSheetMap(workbook, skipRows);
		}
	}

	/**
	 * 从输入流读取所有 Sheet，行数据的返回规则同 {@link #readSheetMap(String, int)}。
	 * 读取会消费输入流，但不关闭它。
	 *
	 * @param inputStream Excel 文件输入流
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return Sheet 名称与行数据的映射，按工作簿中的 Sheet 顺序排列
	 * @throws IllegalArgumentException 输入流为空或 skipRows 小于 0
	 * @throws IOException 输入流读取或工作簿解析失败
	 */
	public static Map<String, List<Map<String, String>>> readSheetMap(InputStream inputStream, int skipRows) throws IOException {
		validateSkipRows(skipRows);
		try (Workbook workbook = openFromStream(inputStream)) {
			return readSheetMap(workbook, skipRows);
		}
	}

	/**
	 * 读取工作簿中的所有 Sheet，行数据的返回规则同 {@link #readSheetMap(String, int)}。
	 * 调用方负责关闭传入的工作簿。
	 *
	 * @param workbook 已打开的工作簿
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return Sheet 名称与行数据的映射，按工作簿中的 Sheet 顺序排列
	 * @throws IllegalArgumentException 工作簿为空或 skipRows 小于 0
	 */
	public static Map<String, List<Map<String, String>>> readSheetMap(Workbook workbook, int skipRows) {
		Assert.notNull(workbook, "工作簿不能为空");
		validateSkipRows(skipRows);
		Map<String, List<Map<String, String>>> sheets = new LinkedHashMap<>(workbook.getNumberOfSheets());
		for (Sheet sheet : workbook) {
			sheets.put(sheet.getSheetName(), getRowList(sheet, skipRows));
		}
		return sheets;
	}

	/**
	 * 按下标读取指定 Sheet，Sheet 下标从 0 开始。
	 * 行映射使用小写 Excel 列名（a、b、…、aa）作为键，保留已定义的空行，不补未定义的行或列。
	 *
	 * @param filePath Excel 文件路径
	 * @param sheetIndex Sheet 下标，从 0 开始
	 * @param skipRows 开头跳过的行数；0 表示不跳过，不能小于 0。按行下标计算，空行或未定义行也计入跳过范围
	 * @return 行数据列表，每行按列名保存单元格原始值文本
	 * @throws IllegalArgumentException 参数不合法或 Sheet 下标不存在
	 * @throws IOException 文件读取或工作簿解析失败
	 */
	public static List<Map<String, String>> readSheet(String filePath, int sheetIndex, int skipRows) throws IOException {
		validateSkipRows(skipRows);
		try (Workbook workbook = openReadOnly(filePath)) {
			return getRowList(workbook.getSheetAt(sheetIndex), skipRows);
		}
	}

	/**
	 * 按名称读取指定 Sheet；行、列规则和 skipRows 语义同 {@link #readSheet(String, int, int)}。
	 *
	 * @param filePath Excel 文件路径
	 * @param sheetName Sheet 名称
	 * @param skipRows 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 行数据列表，每行按列名保存单元格原始值文本
	 * @throws IllegalArgumentException 参数不合法或指定 Sheet 不存在
	 * @throws IOException 文件读取或工作簿解析失败
	 */
	public static List<Map<String, String>> readSheet(String filePath, String sheetName, int skipRows) throws IOException {
		validateSkipRows(skipRows);
		try (Workbook workbook = openReadOnly(filePath)) {
			return getRowList(getSheetByName(workbook, sheetName), skipRows);
		}
	}

	/** 按 Sheet 下标读取，以指定行的显示文本作为键；两个下标均从 0 开始。 */
	public static List<Map<String, String>> readByHeader(String filePath, int sheetIndex, int headerRowIndex) throws IOException {
		try (Workbook workbook = openReadOnly(filePath)) {
			return readByHeader(workbook.getSheetAt(sheetIndex), headerRowIndex);
		}
	}

	/** 按 Sheet 名称读取，以指定行的显示文本作为键；行下标从 0 开始。 */
	public static List<Map<String, String>> readByHeader(String filePath, String sheetName, int headerRowIndex) throws IOException {
		try (Workbook workbook = openReadOnly(filePath)) {
			return readByHeader(getSheetByName(workbook, sheetName), headerRowIndex);
		}
	}

	/**
	 * 以指定行的显示文本为键读取它下方的数据，不关闭工作簿。
	 * 忽略空白表头列，重复表头由后列覆盖；数据值仍使用原始值规则并去掉首尾空白。
	 *
	 * @param headerRowIndex 表头行下标，从 0 开始
	 * @throws IllegalArgumentException 指定的表头行不存在
	 */
	public static List<Map<String, String>> readByHeader(Sheet sheet, int headerRowIndex) {
		Assert.notNull(sheet, "Sheet 不能为空");
		Row header = headerRowIndex >= 0 ? sheet.getRow(headerRowIndex) : null;
		if (header == null) {
			throw new IllegalArgumentException("Sheet " + sheet.getSheetName() + " 不存在指定表头行（下标 " + headerRowIndex + "）");
		}
		String[] titles = new String[Math.max(0, header.getLastCellNum())];
		DataFormatter formatter = new DataFormatter();
		for (Cell cell : header) {
			String title = getDisplayValue(cell, formatter);
			if (title != null && !title.isBlank()) {
				titles[cell.getColumnIndex()] = title.strip();
			}
		}
		return readTitledRows(sheet, headerRowIndex + 1, titles, true);
	}

	/**
	 * 按位置将每组标题映射到相应的 Sheet，不读取未提供标题组的 Sheet。
	 * 标题顺序对应列下标，重复标题由后列覆盖；没有数据的行会被跳过。
	 *
	 * @param filePath Excel 文件路径
	 * @param sheetTitles 每个 Sheet 对应的标题组，按工作簿中的 Sheet 顺序映射
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0。按行下标计算，空行或未定义行也计入跳过范围
	 * @return 按 Sheet 顺序组织的行数据，只读取提供了标题组且存在于工作簿中的 Sheet
	 * @throws IllegalArgumentException 参数不合法
	 * @throws EncryptedDocumentException 工作簿加密或解密失败
	 * @throws InvalidFormatException 工作簿格式不正确
	 * @throws IOException 文件读取失败
	 */
	public static List<List<Map<String, String>>> read(String filePath, List<List<String>> sheetTitles, int skipRows) throws IOException, EncryptedDocumentException, InvalidFormatException {
		validateSkipRows(skipRows);
		return read(filePath, toTitleArrays(sheetTitles), skipRows);
	}

	/**
	 * 二维数组形式的标题映射，读取规则同 {@link #read(String, List, int)}。
	 *
	 * @param filePath Excel 文件路径
	 * @param sheetTitles 每个 Sheet 对应的标题数组，按工作簿中的 Sheet 顺序映射
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 按 Sheet 顺序组织的行数据
	 * @throws IllegalArgumentException 参数不合法
	 * @throws EncryptedDocumentException 工作簿加密或解密失败
	 * @throws InvalidFormatException 工作簿格式不正确
	 * @throws IOException 文件读取失败
	 */
	public static List<List<Map<String, String>>> read(String filePath, String[][] sheetTitles, int skipRows) throws IOException, EncryptedDocumentException, InvalidFormatException {
		validateSkipRows(skipRows);
		try (Workbook workbook = openReadOnly(filePath)) {
			return readTitledSheets(workbook, sheetTitles, skipRows);
		}
	}

	/**
	 * 只读取第一个 Sheet，按列位置使用给定标题作为键；没有 Sheet 时返回空列表。
	 * 数据读取和空行规则同 {@link #read(String, String[][], int)}。
	 *
	 * @param filePath Excel 文件路径
	 * @param titles 第一个 Sheet 的标题，顺序对应列下标
	 * @param skipRows 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 第一个 Sheet 的行数据；工作簿没有 Sheet 时返回空列表
	 * @throws IllegalArgumentException 参数不合法
	 * @throws EncryptedDocumentException 工作簿加密或解密失败
	 * @throws InvalidFormatException 工作簿格式不正确
	 * @throws IOException 文件读取失败
	 */
	public static List<Map<String, String>> read(String filePath, String[] titles, int skipRows) throws IOException, EncryptedDocumentException, InvalidFormatException {
		List<List<Map<String, String>>> sheets = read(filePath, new String[][] {titles}, skipRows);
		return sheets.isEmpty() ? Collections.emptyList() : sheets.get(0);
	}

	/**
	 * 按位置读取 Sheet，规则同 {@link #read(String, List, int)}。
	 * 为兼容旧调用，本组重载会关闭传入的工作簿，即使读取失败。
	 *
	 * @param workbook 已打开的工作簿；方法返回或抛出异常前会被关闭
	 * @param sheetTitleList 每个 Sheet 对应的标题组，按工作簿中的 Sheet 顺序映射
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 按 Sheet 顺序组织的行数据
	 * @throws IllegalArgumentException 参数不合法
	 */
	public static List<List<Map<String, String>>> readWorkBook(Workbook workbook, List<List<String>> sheetTitleList, int skipRows) {
		try {
			return readTitledSheets(workbook, toTitleArrays(sheetTitleList), skipRows);
		} finally {
			IOUtils.close(workbook);
		}
	}

	/**
	 * 只读取第一个 Sheet，按列位置使用给定标题作为键；本方法会关闭传入的工作簿。
	 *
	 * @param workbook 已打开的工作簿；方法返回或抛出异常前会被关闭
	 * @param titles 第一个 Sheet 的标题，顺序对应列下标
	 * @param skipRows 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 按 Sheet 顺序组织的行数据，最多只包含第一个 Sheet 的结果
	 * @throws IllegalArgumentException 参数不合法
	 */
	public static List<List<Map<String, String>>> readWorkBook(Workbook workbook, String[] titles, int skipRows) {
		return readWorkBook(workbook, new String[][] {titles}, skipRows);
	}

	/**
	 * 二维数组形式的标题映射；本方法会关闭传入的工作簿。
	 *
	 * @param workbook 已打开的工作簿；方法返回或抛出异常前会被关闭
	 * @param sheetTitles 每个 Sheet 对应的标题数组，按工作簿中的 Sheet 顺序映射
	 * @param skipRows 每个 Sheet 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 按 Sheet 顺序组织的行数据
	 * @throws IllegalArgumentException 参数不合法
	 */
	public static List<List<Map<String, String>>> readWorkBook(Workbook workbook, String[][] sheetTitles, int skipRows) {
		try {
			return readTitledSheets(workbook, sheetTitles, skipRows);
		} finally {
			IOUtils.close(workbook);
		}
	}

	/**
	 * 获取单元格的原始值文本。日期、百分比等数字格式不改变数值。
	 * 公式仅使用文件中已保存的缓存结果，不重新计算；错误返回如 {@code #DIV/0!} 的文本。
	 * 缺失、空白和空字符串返回 {@code null}。
	 */
	public static String getValue(Cell cell) {
		return ExcelCellValues.rawValue(cell);
	}

	/**
	 * 按 POI 的默认区域设置读取显示文本，例如日期、百分比或补零的数字。
	 * 公式使用缓存结果；空白或空字符串返回 {@code null}。
	 */
	public static String getDisplayValue(Cell cell) {
		return getDisplayValue(cell, new DataFormatter());
	}

	/** 批量读取显示文本时，可在同一线程内复用指定的格式化器。 */
	public static String getDisplayValue(Cell cell, DataFormatter formatter) {
		Assert.notNull(formatter, "单元格格式化器不能为空");
		return ExcelCellValues.displayValue(cell, formatter);
	}

	/**
	 * 检查文件的主文档类型是否为 XML 格式的 Excel 工作簿（如 XLSX、XLSM）。
	 * 不依赖扩展名，不读取工作表；XLS、XLSB、加密的 Office 容器都返回 false。
	 */
	public static boolean isOoxmlWorkbook(String filePath) throws IOException {
		Assert.notBlank(filePath, "文件路径不能为空");
		return ExcelWorkbookFormat.isOoxmlWorkbook(new File(filePath));
	}

	/**
	 * 检查文件是否为 OOXML Excel 工作簿。
	 *
	 * @deprecated 请使用名称更准确的 {@link #isOoxmlWorkbook(String)}。
	 */
	@Deprecated
	public static boolean isExcel2007(String filePath) throws IOException, InvalidFormatException {
		return isOoxmlWorkbook(filePath);
	}

	/**
	 * 仅探测输入流的容器签名：ZIP 返回 true，OLE2 返回 false，不能据此验证工作簿。
	 * 不关闭流；要求流支持 mark/reset，否则会在读取前抛出异常。
	 * 可以由调用方创建并复用同一个 {@link java.io.BufferedInputStream} 来探测和读取。
	 *
	 * @deprecated 本重载仅为旧调用保留；有文件路径时用 {@link #isOoxmlWorkbook(String)} 验证。
	 */
	@Deprecated
	public static boolean isExcel2007(InputStream inputStream) throws IOException, InvalidFormatException {
		Assert.notNull(inputStream, "文件流不能为空");
		if (!inputStream.markSupported()) {
			throw new IllegalArgumentException("文件流必须支持 mark/reset，请包装并复用同一个 BufferedInputStream");
		}
		return switch (FileMagic.valueOf(inputStream)) {
			case OOXML -> true;
			case OLE2 -> false;
			default -> throw new IllegalArgumentException("文件流不是 OLE2 或 ZIP 容器");
		};
	}

	/**
	 * 按小写 Excel 列名读取指定 Sheet 的行数据。
	 * skipRows 按行下标计算：例如 skipRows 为 2 时跳过行下标 0 和 1，即使这些行没有定义。
	 *
	 * @param sheet 待读取的 Sheet
	 * @param skipRows 开头跳过的行数；0 表示不跳过，不能小于 0
	 * @return 行数据列表，保留已定义的空行，不补未定义的行或列
	 */
	protected static List<Map<String, String>> getRowList(Sheet sheet, int skipRows) {
		Assert.notNull(sheet, "Sheet 不能为空");
		validateSkipRows(skipRows);
		List<Map<String, String>> rows = new ArrayList<>(sheet.getPhysicalNumberOfRows());
		for (Row row : sheet) {
			if (row.getRowNum() < skipRows) {
				continue;
			}
			Map<String, String> values = new LinkedHashMap<>(row.getPhysicalNumberOfCells());
			for (Cell cell : row) {
				String column = CellReference.convertNumToColString(cell.getColumnIndex()).toLowerCase(Locale.ROOT);
				values.put(column, getValue(cell));
			}
			rows.add(values);
		}
		return rows;
	}

	private static Workbook openReadOnly(String filePath) throws IOException {
		Assert.notBlank(filePath, "文件路径不能为空");
		// POI 会在关闭以读写模式打开的 XLSX 时保存源文件。
		return WorkbookFactory.create(new File(filePath), null, true);
	}

	private static Workbook openFromStream(InputStream inputStream) throws IOException {
		Assert.notNull(inputStream, "文件流不能为空");
		// 某些 POI 解析路径会关闭流，由入口方法决定是否关闭真正的输入流。
		return WorkbookFactory.create(CloseShieldInputStream.wrap(inputStream));
	}

	private static Sheet getSheetByName(Workbook workbook, String sheetName) {
		Assert.notBlank(sheetName, "Sheet 名称不能为空");
		Sheet sheet = workbook.getSheet(sheetName);
		if (sheet == null) {
			throw new IllegalArgumentException("找不到 Sheet: " + sheetName);
		}
		return sheet;
	}

	private static String[][] toTitleArrays(List<List<String>> titles) {
		Assert.notNull(titles, "Sheet 标题列表不能为空");
		return titles.stream().map(row -> row.toArray(String[]::new)).toArray(String[][]::new);
	}

	/** 校验跳过行数，避免负数导致含义不明或意外的读取结果。 */
	private static void validateSkipRows(int skipRows) {
		if (skipRows < 0) {
			throw new IllegalArgumentException("跳过行数不能小于 0");
		}
	}

	/** 按标题组读取前几个 Sheet；标题组数量同时限定读取的 Sheet 数量。 */
	private static List<List<Map<String, String>>> readTitledSheets(
			Workbook workbook, String[][] sheetTitles, int skipRows) {
		Assert.notNull(workbook, "工作簿不能为空");
		Assert.notNull(sheetTitles, "Sheet 标题数组不能为空");
		validateSkipRows(skipRows);
		// 标题组数也可用来限定只读前几个 Sheet，保持原有的按位置映射行为。
		int count = Math.min(workbook.getNumberOfSheets(), sheetTitles.length);
		List<List<Map<String, String>>> sheets = new ArrayList<>(count);
		for (int index = 0; index < count; index++) {
			sheets.add(readTitledRows(workbook.getSheetAt(index), skipRows, sheetTitles[index], false));
		}
		return sheets;
	}

	/** 从 firstRowIndex 开始，按列下标将单元格映射到对应标题；全空行不加入结果。 */
	private static List<Map<String, String>> readTitledRows(
			Sheet sheet, int firstRowIndex, String[] titles, boolean ignoreNullTitles) {
		List<Map<String, String>> rows = new ArrayList<>();
		for (Row row : sheet) {
			if (row.getRowNum() < firstRowIndex) {
				continue;
			}
			Map<String, String> values = new HashMap<>();
			boolean hasValue = false;
			int lastCell = row.getLastCellNum();
			for (int index = 0; index < titles.length; index++) {
				String title = titles[index];
				if (ignoreNullTitles && title == null) {
					continue;
				}
				Cell cell = index < lastCell ? row.getCell(index, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL) : null;
				String value = getValue(cell);
				if (value != null) {
					value = value.trim();
					hasValue |= !value.isEmpty();
				}
				values.put(title, value);
			}
			if (hasValue) {
				rows.add(values);
			}
		}
		return rows;
	}
}